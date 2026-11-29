package com.gitjoop.batch.send;

import java.time.Duration;

/**
 * 발송 단계의 기다리는 도구(02-architecture.md §2.4 "발송 속도", "429 예외"). 테스트는 실제로 기다리지 않는 가짜를 쓴다.
 * 빈이 없으면 {@link #system()}을 쓴다.
 */
public interface Pauser {

    /** {@code duration}만큼 기다린다. 기다리는 중 인터럽트되면 {@link InterruptedException}. */
    void pause(Duration duration) throws InterruptedException;

    /** 간격을 재는 단조 시계(나노초). {@link System#nanoTime()}과 같은 뜻. */
    long nanoTime();

    /** 실제로 기다리는 구현. */
    static Pauser system() {
        return SystemPauser.INSTANCE;
    }

    /** {@link Thread#sleep(Duration)}과 {@link System#nanoTime()}. */
    enum SystemPauser implements Pauser {
        INSTANCE;

        @Override
        public void pause(Duration duration) throws InterruptedException {
            if (!duration.isNegative() && !duration.isZero()) {
                Thread.sleep(duration);
            }
        }

        @Override
        public long nanoTime() {
            return System.nanoTime();
        }
    }
}
