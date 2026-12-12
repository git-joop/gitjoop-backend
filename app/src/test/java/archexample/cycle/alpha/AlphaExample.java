package archexample.cycle.alpha;

import archexample.cycle.beta.BetaExample;

/** B-13을 일부러 어긴 예시: alpha와 beta가 서로를 import한다. com.gitjoop 밖에 두어 전체 검사에 들어가지 않는다. */
public class AlphaExample {

    public BetaExample beta() {
        return new BetaExample();
    }
}
