package archexample;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.freeze.FreezingArchRule;

/** G-1을 일부러 어긴 예시: 위반을 얼려 두는 FreezingArchRule. com.gitjoop 밖에 두어 전체 검사에 들어가지 않는다. */
public class FrozenRuleExample {

    public static final ArchRule FROZEN =
            FreezingArchRule.freeze(noClasses().should().callMethod(System.class, "currentTimeMillis"));
}
