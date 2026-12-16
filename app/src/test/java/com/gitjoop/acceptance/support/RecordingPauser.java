package com.gitjoop.acceptance.support;

import com.gitjoop.batch.support.Pauser;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 인수 테스트의 발송 대기 도구 (TE-011, gitjoop-docs#86). 실제로 기다리지 않고 기다린 시간만 기록한다.
 * 시계({@link #nanoTime()})는 기다린 만큼만 간다. 그래서 발송 속도 대기(BE-020)가 {@link Thread#sleep}으로 가지 않고,
 * {@link Pauser#system()}도 인수 테스트에서 쓰이지 않는다. 앱의 발송 단계는 이 빈을 받고({@code FakeExternalConfiguration}),
 * 테스트가 직접 만드는 발송 단계도 이 빈을 넘긴다.
 */
public class RecordingPauser implements Pauser {

    private final List<Duration> pauses = Collections.synchronizedList(new ArrayList<>());
    private volatile long nanos;

    @Override
    public synchronized void pause(Duration duration) {
        pauses.add(duration);
        if (!duration.isNegative()) {
            nanos += duration.toNanos();
        }
    }

    @Override
    public long nanoTime() {
        return nanos;
    }

    /** 기다리라고 한 시간들, 부른 순서대로. */
    public List<Duration> pauses() {
        synchronized (pauses) {
            return List.copyOf(pauses);
        }
    }

    public void reset() {
        pauses.clear();
        nanos = 0;
    }
}
