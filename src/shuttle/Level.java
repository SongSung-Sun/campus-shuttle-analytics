package shuttle;

import java.awt.Color;

// 혼잡도 단계 열거형 (혼잡률 = 예상 수요 / 정원)
public enum Level {
    RELAXED("여유", new Color(0x2E9E5B)),
    NORMAL("보통", new Color(0xE67E22)),
    FULL("혼잡", new Color(0xD31945));

    public final String label;
    public final Color color;

    Level(String label, Color color) {
        this.label = label;
        this.color = color;
    }

    // 혼잡률(ratio)에 따른 단계 판별
    public static Level of(double ratio) {
        if (ratio < 0.60) return RELAXED;
        if (ratio < 0.85) return NORMAL;
        return FULL;
    }

    // 현재 혼잡도가 기준 단계(other) 이상인지 비교
    public boolean atLeast(Level other) {
        return ordinal() >= other.ordinal();
    }

    @Override
    public String toString() {
        return label;
    }
}