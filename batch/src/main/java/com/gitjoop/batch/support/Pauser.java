package com.gitjoop.batch.support;

import java.time.Duration;

public interface Pauser {

    void pause(Duration duration) throws InterruptedException;

    long nanoTime();

    static Pauser system() {
        return SystemPauser.INSTANCE;
    }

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
