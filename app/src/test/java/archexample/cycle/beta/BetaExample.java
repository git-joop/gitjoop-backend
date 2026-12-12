package archexample.cycle.beta;

import archexample.cycle.alpha.AlphaExample;

/** B-13을 일부러 어긴 예시: beta가 alpha를 import해 alpha와 순환을 만든다. */
public class BetaExample {

    public AlphaExample alpha() {
        return new AlphaExample();
    }
}
