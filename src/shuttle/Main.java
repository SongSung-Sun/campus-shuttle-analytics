package shuttle;

import javax.swing.*;
import javax.swing.plaf.FontUIResource;
import java.awt.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

// 셔틀버스 혼잡도 프로그램 실행 진입점
public final class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                for (UIManager.LookAndFeelInfo i : UIManager.getInstalledLookAndFeels()) {
                    if ("Nimbus".equals(i.getName())) {
                        UIManager.setLookAndFeel(i.getClassName());
                        break;
                    }
                }
            } catch (Exception ignored) {}

            applyFont();
            new MainFrame().setVisible(true);
        });
    }

    // 시스템에 설치된 한글 폰트를 찾아 Swing 기본 폰트로 일괄 적용
    static void applyFont() {
        Set<String> avail = new HashSet<>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        String pick = "Dialog";
        for (String c : new String[]{"Malgun Gothic", "맑은 고딕", "Apple SD Gothic Neo", "NanumGothic",
                "Noto Sans CJK KR", "Noto Sans KR"}) {
            if (avail.contains(c)) {
                pick = c;
                break;
            }
        }
        for (Object k : Collections.list(UIManager.getDefaults().keys())) {
            if (UIManager.get(k) instanceof FontUIResource) {
                UIManager.put(k, new FontUIResource(pick, Font.PLAIN, 13));
            }
        }
    }
}