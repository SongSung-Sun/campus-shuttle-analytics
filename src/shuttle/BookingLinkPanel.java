package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.*;
import java.net.URI;

// 통학버스 및 연계 교통 예매 사이트 바로가기 패널
public class BookingLinkPanel extends JPanel {

    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color BG_LIGHT = new Color(0xF6F8FA);

    private static final String SUNMOON_BUS_URL = "https://lily.sunmoon.ac.kr/Page2/About/SchoolBus.aspx";

    public BookingLinkPanel() {
        setLayout(new BorderLayout(12, 12));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(18, 22, 18, 22));

        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setBackground(Color.WHITE);
        header.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(14, 18, 14, 18)
        ));
        JLabel title = new JLabel("통학버스 안내 · 연계 교통 예매 바로가기");
        title.setFont(new Font("맑은 고딕", Font.BOLD, 18));
        title.setForeground(PRIMARY_TEAL);

        JLabel sub = new JLabel("선문대학교 공식 통학버스 안내 페이지 및 KTX·시외버스 예매 사이트로 연결됩니다.");
        sub.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        sub.setForeground(new Color(71, 85, 105));

        header.add(title, BorderLayout.NORTH);
        header.add(sub, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(2, 2, 14, 14));
        grid.setOpaque(false);

        grid.add(createLinkCard(
                "선문대학교 통학버스 안내 · 예매",
                "캠퍼스별 통학버스 노선, 승강장 위치, 시간표 및 탑승 안내 공식 페이지",
                SUNMOON_BUS_URL,
                ACCENT_RED,
                true
        ));

        grid.add(createLinkCard(
                "코레일 (KTX 고속열차 통합 예매)",
                "천안아산역 고속열차(KTX · 서울/수서방면 통합) 및 천안역 일반열차 승차권 예매",
                "https://www.korail.com/ticket/main",
                PRIMARY_TEAL,
                false
        ));
        add(grid, BorderLayout.CENTER);
    }

    private JPanel createLinkCard(String titleText, String descText, String url, Color accentColor, boolean highlight) {
        JPanel card = new JPanel(new BorderLayout(8, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(new CompoundBorder(
                new MatteBorder(0, 10, 10, 0, accentColor),
                new EmptyBorder(16, 18, 16, 18)
        ));

        JLabel title = new JLabel(titleText);
        title.setFont(new Font("맑은 고딕", Font.BOLD, 15));
        title.setForeground(highlight ? ACCENT_RED : new Color(30, 41, 59));

        JLabel desc = new JLabel("<html>" + descText + "<br><font color='#64748B'>" + url + "</font></html>");
        desc.setFont(new Font("맑은 고딕", Font.PLAIN, 12));

        JButton btn = new JButton("사이트 바로가기 ↗");
        btn.setBackground(accentColor);
        btn.setForeground(Color.WHITE);
        btn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        btn.setFocusPainted(false);
        btn.setPreferredSize(new Dimension(150, 34));
        btn.addActionListener(e -> openBrowser(url));

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bottom.setOpaque(false);
        bottom.add(btn);

        card.add(title, BorderLayout.NORTH);
        card.add(desc, BorderLayout.CENTER);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    private void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
            } else {
                JOptionPane.showMessageDialog(this, "브라우저를 자동으로 열 수 없습니다.\n주소: " + url);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "사이트 연결 중 오류: " + ex.getMessage());
        }
    }
}