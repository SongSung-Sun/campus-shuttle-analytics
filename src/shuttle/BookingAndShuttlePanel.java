package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.net.URI;

// 4대 연계 교통 예매 바로가기(메인 대형 2x2 카드) + 통학/고속버스 상세 안내 패널
public class BookingAndShuttlePanel extends JPanel {

    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color KORAIL_BLUE = new Color(0x0D47A1);
    private static final Color LINE1_NAVY = new Color(0x1E40AF);
    private static final Color EXPRESS_NAVY = new Color(0x1E3A8A);
    private static final Color INTERCITY_GREEN = new Color(0x2E7D32);
    private static final Color BG_LIGHT = new Color(0xF6F8FA);
    private static final Color BORDER_GRAY = new Color(0xE2E8F0);

    public BookingAndShuttlePanel() {
        setLayout(new BorderLayout(12, 12));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(14, 18, 14, 18));

        // 1. 상단 헤더 배너
        add(createHeaderBanner(), BorderLayout.NORTH);

        // 2. 중앙 메인: 4대 공식 예매 바로가기 대형 2x2 카드 (화면에서 가장 크게 표시)
        add(createFourLargeBookingGrid(), BorderLayout.CENTER);

        // 3. 하단 접이식 상세 안내 (통학버스 요금/매뉴얼 · 성남/안산 노선 · 동양고속 시간표)
        add(createCollapsibleDetailSection(), BorderLayout.SOUTH);
    }

    private JPanel createHeaderBanner() {
        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setBackground(Color.WHITE);
        header.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(12, 16, 12, 16)
        ));

        JLabel title = new JLabel("통학버스 · 연계 교통 4대 공식 예매 바로가기");
        title.setFont(new Font("맑은 고딕", Font.BOLD, 18));
        title.setForeground(PRIMARY_TEAL);

        JLabel sub = new JLabel("캠퍼스 셔틀 하차 후 환승할 시외 통학버스 · 코레일(KTX/1호선 실시간) · 고속버스 · 시외버스 공식 페이지로 바로 연결됩니다.");
        sub.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        sub.setForeground(new Color(71, 85, 105));

        header.add(title, BorderLayout.NORTH);
        header.add(sub, BorderLayout.SOUTH);
        return header;
    }

    // BookingLinkPanel 스타일의 2x2 대형 카드 그리드 (4대 예매 사이트)
    private JPanel createFourLargeBookingGrid() {
        JPanel grid = new JPanel(new GridLayout(2, 2, 16, 16));
        grid.setOpaque(false);

        // 1. 선문대학교 시외 통학버스
        grid.add(createLargeLinkCard(
                "1. 선문대학교 시외 통학버스 예매 (성남·죽전·안산)",
                "등·하교 통학버스 좌석 사전 예약, 잔액 충전 및 승차권 조회 (전날 19:00 마감)",
                "https://smu.busro.net:456/rsvc/",
                "사이트 바로가기 ↗",
                ACCENT_RED,
                true,
                null,
                null,
                null
        ));

        // 2. 코레일 통합 예매 + 1호선 실시간 운행정보 듀얼 바로가기 카드
        grid.add(createLargeLinkCard(
                "2. 코레일 통합 예매 · 1호선 실시간 운행정보",
                "천안아산역 KTX·일반열차 예매 및 수도권 전철 1호선 실시간 열차 위치·운행정보 조회",
                "https://www.letskorail.com/",
                "코레일 바로가기 ↗",
                KORAIL_BLUE,
                false,
                "https://smss.seoulmetro.co.kr/traininfo/traininfoUserView.do",
                "1호선 실시간 운행정보 ↗",
                LINE1_NAVY
        ));

        // 3. 고속버스 티머니 (KOBUS)
        grid.add(createLargeLinkCard(
                "3. 고속버스 티머니 (KOBUS 통합 예매)",
                "서울경부터미널 ↔ 선문대 동양고속 직통 노선 및 전국 고속버스 좌석 예매",
                "https://www.kobus.co.kr/",
                "사이트 바로가기 ↗",
                EXPRESS_NAVY,
                false,
                null,
                null,
                null
        ));

        // 4. 시외버스 티머니GO · 버스타고
        grid.add(createLargeLinkCard(
                "4. 시외버스 티머니GO · 버스타고 예매",
                "천안·아산 시외버스터미널 출발 수도권 및 전국 주요 도시 시외버스 예매",
                "https://txbus.t-money.co.kr/",
                "사이트 바로가기 ↗",
                INTERCITY_GREEN,
                false,
                null,
                null,
                null
        ));

        return grid;
    }

    // BookingLinkPanel과 동일한 좌측·하단 컬러 포인트 대형 카드 컴포넌트 (보조 버튼 지원)
    private JPanel createLargeLinkCard(
            String titleText,
            String descText,
            String primaryUrl,
            String primaryBtnText,
            Color accentColor,
            boolean highlight,
            String secondaryUrl,
            String secondaryBtnText,
            Color secondaryColor
    ) {
        JPanel card = new JPanel(new BorderLayout(10, 10));
        card.setBackground(Color.WHITE);
        card.setBorder(new CompoundBorder(
                new MatteBorder(0, 10, 10, 0, accentColor),
                new EmptyBorder(18, 20, 16, 20)
        ));

        JLabel title = new JLabel(titleText);
        title.setFont(new Font("맑은 고딕", Font.BOLD, 16));
        title.setForeground(highlight ? ACCENT_RED : new Color(20, 30, 45));

        StringBuilder urlHtml = new StringBuilder();
        urlHtml.append("<font color='#64748B'><b>공식 주소:</b> ").append(primaryUrl).append("</font>");
        if (secondaryUrl != null) {
            urlHtml.append("<br><font color='#1E40AF'><b>1호선 실시간:</b> ").append(secondaryUrl).append("</font>");
        }

        JLabel desc = new JLabel("<html><div style='line-height:1.45;'>"
                + descText + "<br><br>"
                + urlHtml
                + "</div></html>");
        desc.setFont(new Font("맑은 고딕", Font.PLAIN, 13));
        desc.setForeground(new Color(51, 65, 85));

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bottom.setOpaque(false);

        if (secondaryUrl != null && secondaryBtnText != null) {
            JButton subBtn = new JButton(secondaryBtnText);
            subBtn.setBackground(secondaryColor != null ? secondaryColor : PRIMARY_TEAL);
            subBtn.setForeground(Color.WHITE);
            subBtn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
            subBtn.setFocusPainted(false);
            subBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            subBtn.setPreferredSize(new Dimension(195, 40));
            subBtn.addActionListener(e -> openBrowser(secondaryUrl));
            bottom.add(subBtn);
        }

        JButton btn = new JButton(primaryBtnText);
        btn.setBackground(accentColor);
        btn.setForeground(Color.WHITE);
        btn.setFont(new Font("맑은 고딕", Font.BOLD, 14));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setPreferredSize(new Dimension(175, 40));
        btn.addActionListener(e -> openBrowser(primaryUrl));
        bottom.add(btn);

        card.add(title, BorderLayout.NORTH);
        card.add(desc, BorderLayout.CENTER);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    // 하단 상세 안내 영역 (기본은 콤팩트하게 표시, 버튼 클릭 시 전체 시간표/요금 펼침)
    private JPanel createCollapsibleDetailSection() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 6));
        wrapper.setOpaque(false);

        JPanel bar = new JPanel(new BorderLayout(10, 0));
        bar.setBackground(Color.WHITE);
        bar.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(8, 14, 8, 14)
        ));

        JLabel summary = new JLabel("<html><b>통학버스·동양고속 핵심 요약:</b> 성남·죽전·안산 편도 6,000원(전날 19:00 예약마감) &nbsp;|&nbsp; 서울경부↔선문대 동양고속 대학생 7,200원</html>");
        summary.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        summary.setForeground(new Color(30, 41, 59));

        JToggleButton toggleBtn = new JToggleButton("상세 노선 · 시간표 · 요금표 펼치기 ▼", false);
        toggleBtn.setBackground(PRIMARY_TEAL);
        toggleBtn.setForeground(Color.WHITE);
        toggleBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        toggleBtn.setFocusPainted(false);
        toggleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        bar.add(summary, BorderLayout.CENTER);
        bar.add(toggleBtn, BorderLayout.EAST);

        JPanel detailContent = new JPanel();
        detailContent.setLayout(new BoxLayout(detailContent, BoxLayout.Y_AXIS));
        detailContent.setBackground(BG_LIGHT);
        detailContent.add(createNoticeAndManualCard());
        detailContent.add(Box.createVerticalStrut(8));
        detailContent.add(createCommuterRouteCard());
        detailContent.add(Box.createVerticalStrut(8));
        detailContent.add(createDongyangExpressCard());

        JScrollPane detailScroll = new JScrollPane(detailContent);
        detailScroll.setPreferredSize(new Dimension(0, 240));
        detailScroll.setBorder(BorderFactory.createLineBorder(BORDER_GRAY));
        detailScroll.getVerticalScrollBar().setUnitIncrement(16);
        detailScroll.setVisible(false);

        toggleBtn.addActionListener(e -> {
            boolean open = toggleBtn.isSelected();
            detailScroll.setVisible(open);
            toggleBtn.setText(open ? "상세 노선 · 시간표 · 요금표 접기 ▲" : "상세 노선 · 시간표 · 요금표 펼치기 ▼");
            revalidate();
            repaint();
        });

        wrapper.add(bar, BorderLayout.NORTH);
        wrapper.add(detailScroll, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel createNoticeAndManualCard() {
        JPanel card = createSectionCard("■ 통학버스 예약 · 요금 및 예약 매뉴얼 핵심 안내", PRIMARY_TEAL);

        String html = "<html><body style='font-family:맑은 고딕; font-size:11.5px; line-height:1.5; color:#1E293B;'>"
                + "• <b>인터넷 예매:</b> <a href='https://smu.busro.net:456/rsvc/'>https://smu.busro.net:456/rsvc/</a> (성남·분당 / 죽전 / 안산 노선 전용) &nbsp;|&nbsp; "
                + "<b>통학버스 관리문의:</b> 041-544-8710 &nbsp;|&nbsp; <b>고객센터:</b> 041-530-2153 (평일 09:00~18:00)<br>"
                + "• <font color='#D31945'><b>현장 현금 승차 금지:</b></font> 사전 미예매자는 승차할 수 없으며, 현장에서 현금 지불 후 승차는 금지됩니다.<br>"
                + "• <b>통학버스 요금:</b> 성남(분당) / 죽전 / 안산 일일권(편도) <b>6,000원</b> (출발 후 교환 및 환불 불가)<br>"
                + "• <b>예약 마감 &amp; 취소 수수료:</b> 등교는 <b>출발 전날 19:00 마감</b>, 하교는 <b>당일 14:30 이후 취소 시 수수료 20% 부과</b>"
                + "</body></html>";

        JEditorPane pane = new JEditorPane("text/html", html);
        pane.setEditable(false);
        pane.setOpaque(false);
        pane.addHyperlinkListener(e -> {
            if (e.getEventType() == javax.swing.event.HyperlinkEvent.EventType.ACTIVATED) {
                openBrowser(e.getURL().toString());
            }
        });

        card.add(pane, BorderLayout.CENTER);
        return card;
    }

    private JPanel createCommuterRouteCard() {
        JPanel card = createSectionCard("■ 성남(분당) · 죽전 · 안산 시외 통학버스 이용노선", PRIMARY_TEAL);

        DefaultTableModel upModel = new DefaultTableModel(
                new String[]{"구분/출발지", "출발장소", "월~목", "금요일", "비고"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        upModel.addRow(new Object[]{"[등교] 성남(분당)", "모란역 8번출구 → 야탑역 하나은행 앞 → 서현역(수내방향 공항버스 정류장 전방 10m)", "07:20", "07:20", "죽전 간이정류장 약 15분 소요"});
        upModel.addRow(new Object[]{"[등교] 동천·죽전", "신분당선 동천역 옆 / 죽전 경부고속도로 간이정류장", "경유", "경유", "성남(분당) 버스 경유"});
        upModel.addRow(new Object[]{"[등교] 안산", "안산 중앙역 택시승강장 맨 뒤 → 상록수역 (본오3동 사무소)", "07:20", "07:20", "중앙역 출발 후 상록수역 5분 소요"});
        upModel.addRow(new Object[]{"[하교] 성남·죽전·안산", "선문대 캠퍼스 승강장 출발 (귀가행)", "16:40", "15:40", "죽전 간이정류장·죽전휴게소 하차 가능"});

        JScrollPane scroll = new JScrollPane(buildStyledTable(upModel, new int[]{135, 370, 65, 65, 210}, 32));
        scroll.setPreferredSize(new Dimension(800, 155));
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private JPanel createDongyangExpressCard() {
        JPanel card = createSectionCard("■ 동양고속버스 시간표 및 요금 (서울경부 ↔ 선문대학교)", EXPRESS_NAVY);

        JPanel tablesRow = new JPanel(new GridLayout(1, 2, 12, 0));
        tablesRow.setOpaque(false);

        DefaultTableModel downModel = new DefaultTableModel(
                new String[]{"[하행] 서울(경부)", "죽전", "신갈", "선문대 도착"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        downModel.addRow(new Object[]{"06:40", "07:00", "07:05", "08:20"});
        downModel.addRow(new Object[]{"07:25", "07:45", "07:50", "09:05"});
        downModel.addRow(new Object[]{"09:20", "09:40", "09:45", "11:00"});
        downModel.addRow(new Object[]{"12:20", "12:40", "12:45", "14:00"});
        downModel.addRow(new Object[]{"16:30", "16:50", "16:55", "18:10"});
        downModel.addRow(new Object[]{"19:50", "20:10", "20:15", "21:30"});

        DefaultTableModel upModel = new DefaultTableModel(
                new String[]{"[상행] 선문대 출발", "서울(경부) 도착"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        upModel.addRow(new Object[]{"06:38", "08:01"});
        upModel.addRow(new Object[]{"09:28", "10:51"});
        upModel.addRow(new Object[]{"12:58", "14:21"});
        upModel.addRow(new Object[]{"15:38", "17:01"});
        upModel.addRow(new Object[]{"17:38", "19:01"});
        upModel.addRow(new Object[]{"19:48", "21:11"});

        JScrollPane leftScroll = new JScrollPane(buildStyledTable(downModel, new int[]{110, 75, 75, 115}, 24));
        leftScroll.setPreferredSize(new Dimension(400, 168));
        JScrollPane rightScroll = new JScrollPane(buildStyledTable(upModel, new int[]{180, 180}, 24));
        rightScroll.setPreferredSize(new Dimension(400, 168));

        tablesRow.add(leftScroll);
        tablesRow.add(rightScroll);
        card.add(tablesRow, BorderLayout.CENTER);
        return card;
    }

    private JPanel createSectionCard(String titleText, Color barColor) {
        JPanel card = new JPanel(new BorderLayout(8, 6));
        card.setBackground(Color.WHITE);
        card.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, barColor),
                new EmptyBorder(8, 12, 8, 12)
        ));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = new JLabel(titleText);
        title.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        title.setForeground(barColor);
        card.add(title, BorderLayout.NORTH);
        return card;
    }

    private JTable buildStyledTable(DefaultTableModel model, int[] widths, int rowHeight) {
        JTable table = new JTable(model);
        table.setRowHeight(rowHeight);
        table.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        table.getTableHeader().setFont(new Font("맑은 고딕", Font.BOLD, 12));
        table.setGridColor(BORDER_GRAY);
        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            if (i != 1 && i != table.getColumnCount() - 1) {
                table.getColumnModel().getColumn(i).setCellRenderer(center);
            }
        }
        return table;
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