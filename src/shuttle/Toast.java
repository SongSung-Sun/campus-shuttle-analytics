package shuttle;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;

// 화면 우측 하단에 잠시 나타나는 버스 아이콘 브랜딩 알림 창
final class Toast {
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color PRIMARY_TEAL = new Color(0x006A79);

    private Toast() {}

    static void show(Window owner, String title, String msg, Color color) {
        if (GraphicsEnvironment.isHeadless()) return;

        JDialog d = new JDialog(owner);
        d.setUndecorated(true);
        d.setAlwaysOnTop(true);
        d.setFocusableWindowState(false);

        JPanel p = new JPanel(new BorderLayout(12, 8));
        p.setBackground(Color.WHITE);

        Border customBorder = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ACCENT_RED, 2),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)
        );
        p.setBorder(customBorder);

        // 좌측 셔틀버스 그림 아이콘
        JLabel busIconLabel = new JLabel(new BusIcon(40, 40, true));
        p.add(busIconLabel, BorderLayout.WEST);

        // 상단 타이틀 영역
        JPanel headerPanel = new JPanel(new BorderLayout(10, 0));
        headerPanel.setOpaque(false);

        JLabel t = new JLabel(title);
        t.setFont(t.getFont().deriveFont(Font.BOLD, 14f));
        t.setForeground(color);
        headerPanel.add(t, BorderLayout.WEST);

        JLabel badge = new JLabel("셔틀버스 혼잡도 프로그램");
        badge.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        badge.setForeground(PRIMARY_TEAL);
        headerPanel.add(badge, BorderLayout.EAST);

        // 중앙 메시지 텍스트
        JLabel m = new JLabel("<html><div style='width:280px; line-height:1.4;'>" + msg + "</div></html>");
        m.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        m.setForeground(new Color(0x333333));

        JPanel contentPanel = new JPanel(new BorderLayout(0, 4));
        contentPanel.setOpaque(false);
        contentPanel.add(headerPanel, BorderLayout.NORTH);
        contentPanel.add(m, BorderLayout.CENTER);

        p.add(contentPanel, BorderLayout.CENTER);

        d.setContentPane(p);
        d.pack();

        Rectangle sc = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        d.setLocation(sc.x + sc.width - d.getWidth() - 16, sc.y + sc.height - d.getHeight() - 16);

        d.setVisible(true);

        Timer timer = new Timer(7000, e -> d.dispose());
        timer.setRepeats(false);
        timer.start();
    }
}