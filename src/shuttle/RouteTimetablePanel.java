package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

// DB 노선별 시간표 조회 및 등/하교 운행 경로 안내 패널
public class RouteTimetablePanel extends JPanel {

    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color PRIMARY_TEAL_DARK = new Color(0x00525E);
    private static final Color BG_LIGHT = new Color(0xF7F9FA);

    private final RouteTimetableRepository repo = new RouteTimetableRepository();
    private final Supplier<Direction> directionSupplier;
    private final Runnable onTimetableSynced;

    private final JComboBox<RouteTimetableRepository.RouteInfo> cbRoute = new JComboBox<>();
    private final JComboBox<String> cbDayType = new JComboBox<>(new String[]{"평일", "토요일", "일요일/휴일"});
    private final JCheckBox chkOnlyFriday = new JCheckBox("금요일만", false);
    private final JLabel lblDirectionTag = new JLabel("등교 (캠퍼스행)");
    private final JLabel lblRoutePath = new JLabel("운행경로: -");
    private final JLabel lblDurationInfo = new JLabel("소요시간: -");
    private final DefaultTableModel tableModel;
    private List<RouteTimetableRepository.ScheduleRow> currentRows = Collections.emptyList();

    public RouteTimetablePanel(Supplier<Direction> directionSupplier, Runnable onTimetableSynced) {
        this.directionSupplier = directionSupplier;
        this.onTimetableSynced = onTimetableSynced;

        setLayout(new BorderLayout(8, 8));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(10, 12, 10, 12));

        // 1. 상단 필터 및 운행경로 안내 카드
        JPanel topCard = new JPanel(new BorderLayout(6, 6));
        topCard.setBackground(Color.WHITE);
        topCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(8, 12, 8, 12)
        ));

        JPanel filterRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filterRow.setOpaque(false);

        JLabel lRoute = new JLabel("노선");
        lRoute.setFont(lRoute.getFont().deriveFont(Font.BOLD, 12f));
        cbRoute.setPreferredSize(new Dimension(195, 26));

        JLabel lDay = new JLabel("요일");
        lDay.setFont(lDay.getFont().deriveFont(Font.BOLD, 12f));
        cbDayType.setPreferredSize(new Dimension(95, 26));

        chkOnlyFriday.setOpaque(false);
        chkOnlyFriday.setSelected(LocalDate.now().getDayOfWeek() == DayOfWeek.FRIDAY);

        lblDirectionTag.setOpaque(true);
        lblDirectionTag.setBackground(new Color(0xEEF6F7));
        lblDirectionTag.setForeground(PRIMARY_TEAL);
        lblDirectionTag.setBorder(new CompoundBorder(
                BorderFactory.createLineBorder(PRIMARY_TEAL),
                new EmptyBorder(3, 8, 3, 8)
        ));
        lblDirectionTag.setFont(lblDirectionTag.getFont().deriveFont(Font.BOLD, 12f));

        JButton btnSync = new JButton("노선 적용");
        btnSync.setBackground(ACCENT_RED);
        btnSync.setForeground(Color.WHITE);
        btnSync.setFocusPainted(false);
        btnSync.setFont(btnSync.getFont().deriveFont(Font.BOLD, 12f));

        JButton btnReset = new JButton("전체 통합 복원");
        btnReset.setBackground(PRIMARY_TEAL_DARK);
        btnReset.setForeground(Color.WHITE);
        btnReset.setFocusPainted(false);
        btnReset.setFont(btnReset.getFont().deriveFont(Font.BOLD, 12f));

        filterRow.add(lRoute);
        filterRow.add(cbRoute);
        filterRow.add(lDay);
        filterRow.add(cbDayType);
        filterRow.add(chkOnlyFriday);
        filterRow.add(lblDirectionTag);
        filterRow.add(btnSync);
        filterRow.add(btnReset);

        JPanel pathPanel = new JPanel(new GridLayout(2, 1, 0, 3));
        pathPanel.setOpaque(false);
        lblRoutePath.setForeground(new Color(0x1E293B));
        lblRoutePath.setFont(lblRoutePath.getFont().deriveFont(Font.BOLD, 13f));
        lblDurationInfo.setForeground(ACCENT_RED);
        lblDurationInfo.setFont(lblDurationInfo.getFont().deriveFont(Font.BOLD, 12f));
        pathPanel.add(lblRoutePath);
        pathPanel.add(lblDurationInfo);

        topCard.add(filterRow, BorderLayout.NORTH);
        topCard.add(pathPanel, BorderLayout.SOUTH);
        add(topCard, BorderLayout.NORTH);

        // 2. 중앙 시간표 테이블
        String[] cols = {"순번", "캠퍼스 출발", "역/터미널 출발", "세부 경유지", "캠퍼스 도착", "금요일", "비고"};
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
        for (int i : new int[]{0, 1, 2, 4, 5}) {
            table.getColumnModel().getColumn(i).setCellRenderer(center);
        }

        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createLineBorder(PRIMARY_TEAL));
        add(sp, BorderLayout.CENTER);

        // 3. 하단 이용 안내 카드
        add(buildShuttleNoticeCard(), BorderLayout.SOUTH);

        loadRoutesFromDb();

        cbRoute.addActionListener(e -> {
            reloadScheduleTable();
            applyCurrentRouteToSystem(false);
        });
        cbDayType.addActionListener(e -> reloadScheduleTable());
        chkOnlyFriday.addActionListener(e -> reloadScheduleTable());
        btnSync.addActionListener(e -> applyCurrentRouteToSystem(true));
        btnReset.addActionListener(e -> {
            Timetable.resetToDefault();
            refreshDirectionDisplay();
            if (onTimetableSynced != null) onTimetableSynced.run();
            JOptionPane.showMessageDialog(this, "전체 노선 통합 시간표로 복원되었습니다.");
        });
    }

    // 상단 방향 변경 시 노선 경로와 소요시간 라벨 갱신
    public void refreshDirectionDisplay() {
        Direction dir = (directionSupplier != null) ? directionSupplier.get() : Direction.TO_CAMPUS;
        boolean isToCampus = (dir == null || dir == Direction.TO_CAMPUS);
        lblDirectionTag.setText(isToCampus ? "방향: 등교 (캠퍼스행)" : "방향: 하교 (역·터미널행)");

        RouteTimetableRepository.RouteInfo route =
                (RouteTimetableRepository.RouteInfo) cbRoute.getSelectedItem();
        String rName = (route != null) ? route.routeName() : Timetable.getActiveRouteName();

        lblRoutePath.setText("운행경로 (" + (isToCampus ? "등교" : "하교") + "): " + Timetable.getRoutePathText(rName, dir));
        lblDurationInfo.setText(Timetable.getDurationAndTrafficText(rName, dir));
    }

    private JComponent buildShuttleNoticeCard() {
        JPanel box = new JPanel(new GridLayout(1, 2, 10, 0));
        box.setOpaque(false);

        JPanel leftNotice = new JPanel(new BorderLayout());
        leftNotice.setBackground(Color.WHITE);
        leftNotice.setBorder(new CompoundBorder(
                new MatteBorder(0, 5, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(8, 12, 8, 12)
        ));
        JLabel lblCardInfo = new JLabel(
                "<html><b>[셔틀버스 이용 및 요금 안내]</b><br>" +
                "• <b>천안아산역 노선: 무료</b> (교통카드 태그 없이 바로 탑승)<br>" +
                "• <b>유료 노선(1,000원)만 교통카드 전용</b> (현금 사용 불가)<br>" +
                "• 모든 선·후불 교통카드 사용 가능 (단, 수협·씨티카드 제외)</html>"
        );
        lblCardInfo.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        leftNotice.add(lblCardInfo, BorderLayout.CENTER);

        JPanel rightNotice = new JPanel(new BorderLayout());
        rightNotice.setBackground(Color.WHITE);
        rightNotice.setBorder(new CompoundBorder(
                new MatteBorder(0, 5, 0, 0, ACCENT_RED),
                new EmptyBorder(8, 12, 8, 12)
        ));
        JLabel lblLostCenter = new JLabel(
                "<html><b>[분실물 및 민원 신고 안내]</b><br>" +
                "• 버스 내 분실물 발생 및 운행 불편 민원 접수<br>" +
                "• <b>셔틀버스 민원/분실물 센터 : <font color='#D31945'>041-544-8710</font></b><br>" +
                "• 탑승 노선명과 출발 시각을 함께 말씀해 주시면 신속히 확인됩니다.</html>"
        );
        lblLostCenter.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        rightNotice.add(lblLostCenter, BorderLayout.CENTER);

        box.add(leftNotice);
        box.add(rightNotice);
        return box;
    }

    private void loadRoutesFromDb() {
        cbRoute.removeAllItems();
        List<RouteTimetableRepository.RouteInfo> routes = repo.findAllRoutes();
        if (routes.isEmpty()) {
            lblRoutePath.setText("※ MySQL DB 연결 확인 필요 (DBConfig.java / shuttle_db)");
            return;
        }
        for (RouteTimetableRepository.RouteInfo r : routes) {
            cbRoute.addItem(r);
        }
        String todayType = RouteTimetableRepository.resolveDayType(LocalDate.now());
        if ("SATURDAY".equals(todayType)) cbDayType.setSelectedIndex(1);
        else if ("SUNDAY".equals(todayType)) cbDayType.setSelectedIndex(2);
        else cbDayType.setSelectedIndex(0);

        reloadScheduleTable();
    }

    private String getSelectedDayTypeCode() {
        int idx = cbDayType.getSelectedIndex();
        if (idx == 1) return "SATURDAY";
        if (idx == 2) return "SUNDAY";
        return "WEEKDAY";
    }

    private void reloadScheduleTable() {
        RouteTimetableRepository.RouteInfo route =
                (RouteTimetableRepository.RouteInfo) cbRoute.getSelectedItem();
        if (route == null) return;

        refreshDirectionDisplay();
        String dayType = getSelectedDayTypeCode();
        tableModel.setRowCount(0);

        if (route.weekdayOnly() && !"WEEKDAY".equals(dayType)) {
            lblDurationInfo.setText("※ [" + route.routeName() + "] 노선은 평일 전용 노선으로 주말에는 운행하지 않습니다.");
            currentRows = Collections.emptyList();
            return;
        }

        currentRows = repo.findSchedules(route.routeId(), dayType);
        for (RouteTimetableRepository.ScheduleRow row : currentRows) {
            if (chkOnlyFriday.isSelected() && "WEEKDAY".equals(dayType) && !row.friOperated()) {
                continue;
            }
            tableModel.addRow(new Object[]{
                    row.seqNo(),
                    row.campusDepStr(),
                    row.stationDepStr(),
                    row.subStopInfo() != null ? row.subStopInfo() : "-",
                    row.campusArrStr(),
                    row.friOperated() ? "O" : "X",
                    row.specialNote() != null ? row.specialNote() : ""
            });
        }
    }

    private void applyCurrentRouteToSystem(boolean showPopup) {
        RouteTimetableRepository.RouteInfo route =
                (RouteTimetableRepository.RouteInfo) cbRoute.getSelectedItem();
        List<LocalTime> slots = extractDepartureTimes();
        if (route == null || slots.isEmpty()) {
            if (showPopup) JOptionPane.showMessageDialog(this, "연동할 운행 시간표가 없습니다.");
            return;
        }
        Timetable.applyCustomRoute(route.routeName(), slots);
        if (onTimetableSynced != null) onTimetableSynced.run();

        if (showPopup) {
            JOptionPane.showMessageDialog(this,
                    String.format("[%s] 노선 시간표(%d회차)가 예측 시스템에 적용되었습니다.",
                            route.routeName(), slots.size()));
        }
    }

    private List<LocalTime> extractDepartureTimes() {
        List<LocalTime> times = new ArrayList<>();
        for (RouteTimetableRepository.ScheduleRow r : currentRows) {
            if (chkOnlyFriday.isSelected() && "WEEKDAY".equals(getSelectedDayTypeCode()) && !r.friOperated()) {
                continue;
            }
            if (r.campusDep() != null) times.add(r.campusDep());
            else if (r.stationDep() != null) times.add(r.stationDep());
        }
        return times;
    }
}