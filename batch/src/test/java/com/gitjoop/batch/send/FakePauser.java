package com.gitjoop.batch.send;

import com.gitjoop.batch.support.Pauser;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * 실제로 기다리지 않는 대기 도구. 기다린 시간을 기록하고, 시계({@link #nanoTime()})는 기다린 만큼만 간다.
 * {@link #interruptNextPause()}면 다음 기다림에서 {@link InterruptedException}을 던진다(앱 종료 흉내).
 */
class FakePauser implements Pauser {

    private final List<Duration> pauses = Collections.synchronizedList(new ArrayList<>());
    private volatile long nanos;
    private volatile boolean interruptNext;
    private volatile Consumer<Duration> onPause = duration -> {};

    @Override
    public synchronized void pause(Duration duration) throws InterruptedException {
        if (interruptNext) {
            interruptNext = false;
            throw new InterruptedException("테스트: 기다리는 중 앱 종료");
        }
        pauses.add(duration);
        nanos += duration.toNanos();
        onPause.accept(duration);
    }

    @Override
    public long nanoTime() {
        return nanos;
    }

    List<Duration> pauses() {
        return List.copyOf(pauses);
    }

    /** 기다릴 때마다 할 일(기다리는 사이 DB가 돌아오는 상황 등). */
    void onPause(Consumer<Duration> action) {
        onPause = action;
    }

    void interruptNextPause() {
        interruptNext = true;
    }

    void reset() {
        pauses.clear();
        nanos = 0;
        interruptNext = false;
        onPause = duration -> {};
    }
}
