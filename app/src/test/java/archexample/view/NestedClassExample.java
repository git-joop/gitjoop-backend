package archexample.view;

/** B-14를 일부러 어긴 예시: view 아래 record 안에 둔 중첩 일반 클래스({@link Helper}). com.gitjoop 밖에 두어 전체 검사에 들어가지 않는다. */
public record NestedClassExample(String label) {

    public static final class Helper {}
}
