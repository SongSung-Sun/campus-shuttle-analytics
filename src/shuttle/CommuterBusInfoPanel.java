package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.net.URI;

// 시외 통학버스(성남/안산) 및 동양고속버스(서울경부) 통합 안내 + 예매 바로가기 패널
public class CommuterBusInfoPanel extends JPanel {

    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color KORAIL_BLUE = new Color(0x0D47A1);
    private static final Color BG_LIGHT = new Color(0xF6F8FA);
    private static final Color BORDER_GRAY = new Color(0xE2E8F0);

    public CommuterBusInfoPanel() {
        setLayout(new BorderLayout(10, 10));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        add(createShortcutHeader(), BorderLayout.NORTH);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(BG_LIGHT);

        content.add(createNoticeAndManualCard());
        content.add(Box.createVerticalStrut(12));
        content.add(createCommuterRouteCard());
        content.add(Box.createVerticalStrut(12));
        content.add(createDongyangExpressCard());
        content.add(Box.createVerticalStrut(16));

        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);
    }

    // 1. 상단 예매 바로가기 (선문대 통학버스 + 코레일 2종만 유지)
    private JPanel createShortcutHeader() {
        JPanel card = new JPanel(new BorderLayout(10, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(12, 16, 12, 16)
        ));

        JLabel title = new JLabel("예매 바로가기 (선문대 시외 통학버스 · 코레일)");
        title.setFont(new Font("맑은 고딕", Font.BOLD, 16));
        title.setForeground(PRIMARY_TEAL);

        JLabel sub = new JLabel("인터넷 예매: https://smu.busro.net:456/rsvc/  |  통학버스 관리문의: 041-544-8710  |  예매시스템 고객센터: 041-530-2153");
        sub.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        sub.setForeground(new Color(71, 85, 105));

        JPanel left = new JPanel(new GridLayout(2, 1, 0, 3));
        left.setOpaque(false);
        left.add(title);
        left.add(sub);

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 2));
        btnPanel.setOpaque(false);

        JButton smuBusBtn = createLinkButton("선문대 통학버스 예매하기 (성남·안산)", PRIMARY_TEAL, "https://smu.busro.net:456/rsvc/");
        JButton korailBtn = createLinkButton("코레일 예매 (KTX · 1호선 · ITX)", KORAIL_BLUE, "https://www.letskorail.com/");

        btnPanel.add(smuBusBtn);
        btnPanel.add(korailBtn);

        card.add(left, BorderLayout.CENTER);
        card.add(btnPanel, BorderLayout.EAST);
        return card;
    }

    // 2. 통학버스 예약 및 상담 + 유의사항 + 사용자 매뉴얼 요약
    private JPanel createNoticeAndManualCard() {
        JPanel card = createSectionCard("1. 통학버스 예약 · 요금 및 예약 매뉴얼 핵심 안내", PRIMARY_TEAL);

        String html = "<html><body style='font-family:맑은 고딕; font-size:11.5px; line-height:1.55; color:#1E293B;'>"
                + "<b>[통학버스 예약 및 상담]</b><br>"
                + "• <b>인터넷 예매:</b> <a href='https://smu.busro.net:456/rsvc/'>https://smu.busro.net:456/rsvc/</a> (성남·분당 / 죽전 / 안산 노선 전용)<br>"
                + "• <b>통학버스 관리문의:</b> 041-544-8710 &nbsp;|&nbsp; <b>예매시스템 고객센터:</b> 041-530-2153 (평일 09:00~18:00)<br><br>"
                + "<b>[이용 시 유의사항 및 요금]</b><br>"
                + "• <b>사전 예약제 운행:</b> 월요일 등교를 희망하는 기숙사 입주자·인근 원룸 자취생도 반드시 사전 예약 필수<br>"
                + "• <font color='#D31945'><b>현장 현금 승차 금지:</b></font> 사전 미예매자는 승차할 수 없으며, 현장에서 현금 지불 후 승차는 금지됩니다.<br>"
                + "• <b>통학버스 요금:</b> 성남(분당) / 죽전 / 안산 일일권(편도) <b>6,000원</b> (선·후불교통카드 가능-시티·수협 제외 / <b>차량 출발 후 교환 및 환불 불가</b>)<br><br>"
                + "<b>[통학버스 예약 매뉴얼 요약 (모바일/PC 공통)]</b><br>"
                + "• <b>이용 순서:</b> ① 회원가입(학번 입력, 미발급 시 휴대폰번호) → ② 잔액관리(충전) → ③ 승차권예매(등·하교/노선/탑승장소/좌석 선택) → ④ 예매조회/검표<br>"
                + "• <b>예약 마감 &amp; 취소 수수료:</b> 등교는 <b>버스 출발 전날 19:00 마감</b>(이후 취소 시 수수료 20% 부과), 하교는 <b>당일 14:30 이후 취소 시 수수료 20% 부과</b><br>"
                + "• <b>환불 규정:</b> 환불 금액은 예매시스템 잔액으로 전환됩니다. (단, 졸업·자퇴·군휴학 등은 현금 환불 / 미탑승 시 환불 불가)<br>"
                + "• <font color='#D31945'><b>검표 주의사항:</b></font> 예매조회의 <b>[검표하기] 버튼은 반드시 탑승 시 기사님을 통해서만 진행</b>해야 하며, 탑승자가 직접 클릭할 경우 승차 불가 처리됩니다."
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

    // 3. 성남(분당)/죽전/안산 등·하교 노선표
    private JPanel createCommuterRouteCard() {
        JPanel card = createSectionCard("2. 성남(분당) · 죽전 · 안산 통학버스 이용노선 (예매: smu.busro.net)", PRIMARY_TEAL);

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        JLabel upTitle = new JLabel("■ 등교 통학버스 (학교행)");
        upTitle.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        upTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        DefaultTableModel upModel = new DefaultTableModel(
                new String[]{"출발지", "출발장소", "월~목요일", "금요일", "비고"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        upModel.addRow(new Object[]{"성남 (분당)", "모란역 8번출구 50m 이동 후 좌회전 200m '썬 광고 산업 간판재료총판' 앞 → 야탑역 하나은행 앞 → 서현역(수내방향 공항버스 정류장 전방 10m)", "07:20", "07:20", "모란출발 후 야탑 약 10분, 죽전간이정류장 15분 소요예상"});
        upModel.addRow(new Object[]{"동천역 BS", "신분당선 동천역 옆 경부고속도로 간이 정류장", "경유", "경유", "성남(분당) 버스 경유함 (기점 출발 후 약 20분 소요)"});
        upModel.addRow(new Object[]{"죽전", "경부고속도로 간이 정류장", "경유", "경유", "성남(분당) 버스 경유함"});
        upModel.addRow(new Object[]{"안산", "안산 중앙역 택시승강장 맨 뒤 → 상록수역 (본오3동 사무소)", "07:20", "07:20", "중앙역 출발 후 상록수역 5분 소요"});

        JTable upTable = buildStyledTable(upModel, new int[]{95, 360, 70, 70, 230}, 46);
        JScrollPane upScroll = new JScrollPane(upTable);
        upScroll.setPreferredSize(new Dimension(800, 215));
        upScroll.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel downTitle = new JLabel("■ 하교 통학버스 (귀가행)");
        downTitle.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        downTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        DefaultTableModel downModel = new DefaultTableModel(
                new String[]{"운행 노선", "월~목요일", "금요일", "비고"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        downModel.addRow(new Object[]{
                "성남(분당), 죽전, 신갈(간이정류장), 안산",
                "16:40",
                "15:40",
                "성남(분당)행 이용 시 죽전 간이정류장 하차 후 분당선 죽전역 또는 죽전휴게소 하차 후 신분당선 동천역 이용 가능"
        });

        JTable downTable = buildStyledTable(downModel, new int[]{240, 80, 80, 425}, 42);
        JScrollPane downScroll = new JScrollPane(downTable);
        downScroll.setPreferredSize(new Dimension(800, 72));
        downScroll.setAlignmentX(Component.LEFT_ALIGNMENT);

        body.add(upTitle);
        body.add(Box.createVerticalStrut(4));
        body.add(upScroll);
        body.add(Box.createVerticalStrut(10));
        body.add(downTitle);
        body.add(Box.createVerticalStrut(4));
        body.add(downScroll);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    // 4. 동양고속버스 (서울경부 ↔ 선문대) 시간표 및 요금표
    private JPanel createDongyangExpressCard() {
        JPanel card = createSectionCard("3. 동양고속버스 이용안내 (서울경부고속버스터미널 ↔ 선문대학교)", new Color(0x1E3A8A));

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        JLabel info = new JLabel("<html>• <b>운행구분:</b> 평일/토요일/일요일 상시 운행 &nbsp;|&nbsp; <b>승차장:</b> 공학관 옆 셔틀버스정류장(천안아산역 탑승구 바로 옆) &nbsp;|&nbsp; <b>하차장:</b> 본관 앞</html>");
        info.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        info.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel tablesRow = new JPanel(new GridLayout(1, 2, 12, 0));
        tablesRow.setOpaque(false);
        tablesRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 하행 표 (서울경부 -> 선문대)
        DefaultTableModel downModel = new DefaultTableModel(
                new String[]{"[하행] 서울(경부)", "죽전", "신갈", "선문대(본관) 도착"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        downModel.addRow(new Object[]{"06:40", "07:00", "07:05", "08:20"});
        downModel.addRow(new Object[]{"07:25", "07:45", "07:50", "09:05"});
        downModel.addRow(new Object[]{"09:20", "09:40", "09:45", "11:00"});
        downModel.addRow(new Object[]{"12:20", "12:40", "12:45", "14:00"});
        downModel.addRow(new Object[]{"16:30", "16:50", "16:55", "18:10"});
        downModel.addRow(new Object[]{"19:50", "20:10", "20:15", "21:30"});

        // 상행 표 (선문대 -> 서울경부)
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

        JScrollPane leftScroll = new JScrollPane(buildStyledTable(downModel, new int[]{110, 75, 75, 125}, 25));
        leftScroll.setPreferredSize(new Dimension(400, 180));
        JScrollPane rightScroll = new JScrollPane(buildStyledTable(upModel, new int[]{180, 180}, 25));
        rightScroll.setPreferredSize(new Dimension(400, 180));

        tablesRow.add(leftScroll);
        tablesRow.add(rightScroll);

        // 요금 안내 표
        JLabel fareTitle = new JLabel("■ 동양고속 요금안내 (선문대학교 도착 기준 / 학생증 제시 요구 가능)");
        fareTitle.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        fareTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        DefaultTableModel fareModel = new DefaultTableModel(
                new String[]{"탑승장소", "서울경부터미널", "죽전", "신갈영덕", "비고"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        fareModel.addRow(new Object[]{"일반", "8,600원", "6,900원", "6,400원", "서울경부터미널 내 매표소 현장 발권 가능"});
        fareModel.addRow(new Object[]{"학생 (대학생 포함)", "7,200원", "5,500원", "5,100원", "죽전·신갈영덕·선문대는 매표소 없음 ('고속버스 티머니' 앱 발권)"});
        fareModel.addRow(new Object[]{"아동", "4,500원", "3,500원", "3,200원", "정기권도 '고속버스 티머니' 앱에서 구매 가능"});

        JScrollPane fareScroll = new JScrollPane(buildStyledTable(fareModel, new int[]{130, 100, 90, 90, 410}, 26));
        fareScroll.setPreferredSize(new Dimension(800, 108));
        fareScroll.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 발권 및 문의 버튼 바
        JPanel expressFooter = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        expressFooter.setOpaque(false);
        expressFooter.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel contact = new JLabel("문의: 02-535-3111  |  인터넷 예매: KOBUS (www.kobus.co.kr) / 모바일 앱: '고속버스 티머니'");
        contact.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        expressFooter.add(contact);
        expressFooter.add(createLinkButton("KOBUS 고속버스예매", new Color(0x1E3A8A), "https://www.kobus.co.kr/"));
        expressFooter.add(createLinkButton("동양고속 홈페이지", new Color(0x475569), "http://www.dyexpress.co.kr/"));

        body.add(info);
        body.add(Box.createVerticalStrut(8));
        body.add(tablesRow);
        body.add(Box.createVerticalStrut(10));
        body.add(fareTitle);
        body.add(Box.createVerticalStrut(4));
        body.add(fareScroll);
        body.add(Box.createVerticalStrut(6));
        body.add(expressFooter);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JPanel createSectionCard(String titleText, Color barColor) {
        JPanel card = new JPanel(new BorderLayout(8, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, barColor),
                new EmptyBorder(12, 14, 12, 14)
        ));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = new JLabel(titleText);
        title.setFont(new Font("맑은 고딕", Font.BOLD, 14));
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

    private JButton createLinkButton(String text, Color bg, String url) {
        JButton btn = new JButton(text);
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(e -> openBrowser(url));
        return btn;
    }

    private void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(new URI(url));
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "링크 열기 실패: " + url, "안내", JOptionPane.INFORMATION_MESSAGE);
        }
    }
}