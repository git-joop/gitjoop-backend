package archexample.view.ok;

/** B-14를 지킨 예시: view 아래의 record. 다른 enum으로 switch해 컴파일러가 합성 클래스(CardExample$1)를 만든다. */
public record CardExample(KindExample kind) {

    public String arrow() {
        return switch (kind) {
            case UP -> "▲";
            case DOWN -> "▼";
        };
    }
}
