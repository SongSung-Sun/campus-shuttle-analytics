package shuttle;

// 운행 방향(등교/하교)을 나타내는 열거형
public enum Direction {
    TO_CAMPUS("등교", "정류장 -> 캠퍼스"),
    FROM_CAMPUS("하교", "캠퍼스 -> 정류장");

    public final String label;
    public final String path;

    Direction(String label, String path) {
        this.label = label;
        this.path = path;
    }

    @Override
    public String toString() {
        return label;
    }

    // 문자열 라벨 또는 상수명으로 Direction 열거 상수 조회
    public static Direction parse(String s) {
        for (Direction d : values()) {
            if (d.label.equals(s) || d.name().equals(s)) {
                return d;
            }
        }
        throw new IllegalArgumentException("알 수 없는 방향: " + s);
    }
}