package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

// 과거 셔틀버스 탑승 수요 이력 조회 및 데이터 관리 패널
public class HistoryPanel extends JPanel {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color BG_LIGHT = new Color(0xF7F9FA);

    private final HistoryRepository repo;
    private final Runnable onDataChanged;

    private final JComboBox<String> filterDirBox = new JComboBox<>(new String[]{"전체 방향", "등교", "하교"});
    private final JComboBox<String> filterRouteBox = new JComboBox<>(new String[]{
            "전체 노선", "아산/탕정역", "천안역", "천안터미널", "온양온천역"
    });
    private final JLabel countLabel = new JLabel("총 0건");
    private final DefaultTableModel tableModel;

    public HistoryPanel(HistoryRepository repo, Runnable onDataChanged) {
        this.repo = repo;
        this.onDataChanged = onDataChanged;

        setLayout(new BorderLayout(8, 8));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(10, 14, 10, 14));

        // 1. 상단 필터 및 데이터 관리 바
        JPanel topCard = new JPanel(new BorderLayout(8, 0));
        topCard.setBackground(Color.WHITE);
        topCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(8, 12, 8, 12)
        ));

        JPanel leftControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftControls.setOpaque(false);
        leftControls.add(new JLabel("방향 필터:"));
        leftControls.add(filterDirBox);
        leftControls.add(new JLabel("노선 필터:"));
        leftControls.add(filterRouteBox);

        countLabel.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        countLabel.setForeground(PRIMARY_TEAL);
        leftControls.add(Box.createHorizontalStrut(8));
        leftControls.add(countLabel);

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightControls.setOpaque(false);

        JButton btnReload = new JButton("새로고침");
        styleBtn(btnReload, PRIMARY_TEAL);

        JButton btnRegen = new JButton("기본 21일 이력 재생성");
        styleBtn(btnRegen, ACCENT_RED);

        rightControls.add(btnReload);
        rightControls.add(btnRegen);

        topCard.add(leftControls, BorderLayout.WEST);
        topCard.add(rightControls, BorderLayout.EAST);
        add(topCard, BorderLayout.NORTH);

        // 2. 중앙 이력 테이블
        String[] cols = {"날짜", "출발 시각", "방향", "노선", "탑승 인원", "정원", "혼잡률", "혼잡 단계", "날씨"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        JTable table = new JTable(tableModel);
        table.setRowHeight(24);
        table.getTableHeader().setBackground(PRIMARY_TEAL);
        table.getTableHeader().setForeground(Color.WHITE);
        table.getTableHeader().setFont(table.getTableHeader().getFont().deriveFont(Font.BOLD, 12f));
        table.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        for (int i = 0; i < cols.length; i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(center);
        }

        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createLineBorder(PRIMARY_TEAL));
        add(sp, BorderLayout.CENTER);

        // 3. 하단 수동 이력 추가 폼
        add(buildAddRecordCard(), BorderLayout.SOUTH);

        filterDirBox.addActionListener(e -> reloadTable());
        filterRouteBox.addActionListener(e -> reloadTable());
        btnReload.addActionListener(e -> reloadTable());
        btnRegen.addActionListener(e -> {
            int ans = JOptionPane.showConfirmDialog(this,
                    "기존 CSV 이력을 초기화하고 최근 21일 기준 패턴 데이터를 다시 생성할까요?",
                    "이력 데이터 재생성", JOptionPane.YES_NO_OPTION);
            if (ans == JOptionPane.YES_OPTION) {
                repo.regenerate();
                reloadTable();
                if (onDataChanged != null) onDataChanged.run();
            }
        });

        reloadTable();
    }

    private JComponent buildAddRecordCard() {
        JPanel card = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        card.setBackground(Color.WHITE);
        card.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, ACCENT_RED),
                new EmptyBorder(6, 10, 6, 10)
        ));

        JLabel title = new JLabel("[실측 탑승 이력 추가]");
        title.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        title.setForeground(ACCENT_RED);

        JTextField dateField = new JTextField(LocalDate.now().toString(), 9);
        JTextField timeField = new JTextField("08:30", 5);
        JComboBox<Direction> dirBox = new JComboBox<>(Direction.values());
        JComboBox<String> routeBox = new JComboBox<>(HistoryRepository.ROUTE_NAMES);
        JSpinner demandSpinner = new JSpinner(new SpinnerNumberModel(35, 0, 80, 1));
        JComboBox<Weather> weatherBox = new JComboBox<>(Weather.values());

        JButton btnAdd = new JButton("이력 저장");
        styleBtn(btnAdd, PRIMARY_TEAL);

        btnAdd.addActionListener(e -> {
            try {
                LocalDate d = LocalDate.parse(dateField.getText().trim());
                LocalTime t = LocalTime.parse(timeField.getText().trim());
                Direction dir = (Direction) dirBox.getSelectedItem();
                String route = (String) routeBox.getSelectedItem();
                int demand = (Integer) demandSpinner.getValue();
                Weather wx = (Weather) weatherBox.getSelectedItem();

                repo.add(new UsageRecord(d, t, dir, demand, Timetable.CAPACITY, wx, route));
                repo.save();
                reloadTable();
                if (onDataChanged != null) onDataChanged.run();
                JOptionPane.showMessageDialog(this, "탑승 이력이 저장되고 예측 모델에 반영되었습니다.");
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "날짜(YYYY-MM-DD) 또는 시각(HH:mm) 형식을 확인해 주세요.");
            }
        });

        card.add(title);
        card.add(new JLabel("날짜:"));
        card.add(dateField);
        card.add(new JLabel("시각:"));
        card.add(timeField);
        card.add(new JLabel("방향:"));
        card.add(dirBox);
        card.add(new JLabel("노선:"));
        card.add(routeBox);
        card.add(new JLabel("탑승인원:"));
        card.add(demandSpinner);
        card.add(new JLabel("날씨:"));
        card.add(weatherBox);
        card.add(btnAdd);

        return card;
    }

    public void reloadTable() {
        tableModel.setRowCount(0);
        String dirSel = (String) filterDirBox.getSelectedItem();
        String routeSel = (String) filterRouteBox.getSelectedItem();

        List<UsageRecord> list = repo.all().stream()
                .filter(r -> "전체 방향".equals(dirSel) || r.dir().label.equals(dirSel))
                .filter(r -> "전체 노선".equals(routeSel) || HistoryRepository.matchesRoute(r.routeName(), routeSel))
                .sorted(Comparator.comparing(UsageRecord::date).reversed()
                        .thenComparing(UsageRecord::time))
                .limit(500)
                .toList();

        for (UsageRecord r : list) {
            double ratio = r.ratio();
            Level lv = Level.of(ratio);
            tableModel.addRow(new Object[]{
                    r.date().toString(),
                    r.time().format(HM),
                    r.dir().label,
                    r.routeName(),
                    r.demand() + "명",
                    r.capacity() + "명",
                    Math.round(ratio * 100) + "%",
                    lv.label,
                    r.weather().label
            });
        }
        countLabel.setText("표시 건수: " + list.size() + "건 (전체 " + repo.all().size() + "건)");
    }

    private static void styleBtn(JButton btn, Color bg) {
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setOpaque(true);
        btn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
    }
}