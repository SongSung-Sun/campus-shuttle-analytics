package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.sql.*;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

// 노선별 DB 시간표 및 외부 CSV(타대학·기업용) 시간표 조회 · 적용 패널
public class RouteTimetablePanel extends JPanel {

    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color BG_LIGHT = new Color(0xF6F8FA);
    private static final Color UNION_YELLOW_BG = new Color(0xFEF9C3);
    private static final Color UNION_YELLOW_SEL = new Color(0xFDE047);
    private static final Color UNION_BROWN_FG = new Color(0x854D0E);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private static final String[] DEFAULT_DB_ROUTES = {
            "천안아산역(KTX)", "천안터미널", "천안역", "온양온천역/아산터미널"
    };

    private final Supplier<Direction> dirSupplier;
    private final Runnable onRouteChanged;
    private final RouteTimetableRepository routeRepo = new RouteTimetableRepository();

    private final JComboBox<String> routeCombo = new JComboBox<>(DEFAULT_DB_ROUTES);
    private final JComboBox<String> dayTypeCombo = new JComboBox<>(
            new String[]{"평일 (WEEKDAY)", "토요일 (SATURDAY)", "일요일 (SUNDAY)"}
    );
    private final JLabel dbStatusLabel = new JLabel("DB 상태 확인 중...");
    private final JLabel routeInfoLabel = new JLabel();
    private final DefaultTableModel model;
    private boolean suppressComboEvents = false;

    public RouteTimetablePanel(Supplier<Direction> dirSupplier, Runnable onRouteChanged) {
        this.dirSupplier = dirSupplier;
        this.onRouteChanged = onRouteChanged;

        setLayout(new BorderLayout(10, 10));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        JPanel topCard = new JPanel(new BorderLayout(8, 8));
        topCard.setBackground(Color.WHITE);
        topCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(10, 14, 10, 14)
        ));

        JPanel headerControls = new JPanel(new GridLayout(2, 1, 0, 6));
        headerControls.setOpaque(false);

        // 1행: 기존 DB 노선 조회 컨트롤 바
        JPanel controlBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controlBar.setOpaque(false);
        controlBar.add(new JLabel("노선 선택:"));
        controlBar.add(routeCombo);
        controlBar.add(new JLabel("요일 구분:"));
        controlBar.add(dayTypeCombo);

        JButton loadBtn = new JButton("DB 시간표 조회 및 적용");
        loadBtn.setBackground(PRIMARY_TEAL);
        loadBtn.setForeground(Color.WHITE);
        loadBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        loadBtn.setFocusPainted(false);
        loadBtn.addActionListener(e -> loadAndApplyTimetable());
        controlBar.add(loadBtn);

        dbStatusLabel.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        controlBar.add(Box.createHorizontalStrut(10));
        controlBar.add(dbStatusLabel);

        // 2행: 타 대학 · 기업 확장용 CSV 불러오기 컨트롤 바
        JPanel csvControlBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        csvControlBar.setOpaque(false);

        JLabel csvTag = new JLabel("[타대학·기업 확장]");
        csvTag.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        csvTag.setForeground(PRIMARY_TEAL);

        JButton importCsvBtn = new JButton("CSV 노선 불러오기");
        importCsvBtn.setBackground(new Color(0x0F766E));
        importCsvBtn.setForeground(Color.WHITE);
        importCsvBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        importCsvBtn.setFocusPainted(false);
        importCsvBtn.addActionListener(e -> onImportCsvClicked());

        JButton sampleCsvBtn = new JButton("샘플 CSV 양식 저장");
        sampleCsvBtn.setBackground(new Color(0xF1F5F9));
        sampleCsvBtn.setForeground(new Color(0x1E293B));
        sampleCsvBtn.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        sampleCsvBtn.setFocusPainted(false);
        sampleCsvBtn.addActionListener(e -> onExportSampleCsvClicked());

        JButton clearCsvBtn = new JButton("CSV 노선 초기화");
        clearCsvBtn.setBackground(new Color(0xFEF2F2));
        clearCsvBtn.setForeground(ACCENT_RED);
        clearCsvBtn.setFont(new Font("맑은 고딕", Font.PLAIN, 11));
        clearCsvBtn.setFocusPainted(false);
        clearCsvBtn.addActionListener(e -> onClearCsvClicked());

        JLabel csvHint = new JLabel("※ 기존 DB 노선은 그대로 유지되며, CSV 파일 추가 시 '[CSV] 노선명'으로 함께 선택 가능합니다.");
        csvHint.setFont(new Font("맑은 고딕", Font.PLAIN, 11));
        csvHint.setForeground(new Color(71, 85, 105));

        csvControlBar.add(csvTag);
        csvControlBar.add(importCsvBtn);
        csvControlBar.add(sampleCsvBtn);
        csvControlBar.add(clearCsvBtn);
        csvControlBar.add(csvHint);

        headerControls.add(controlBar);
        headerControls.add(csvControlBar);

        routeInfoLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        routeInfoLabel.setForeground(new Color(51, 65, 85));

        topCard.add(headerControls, BorderLayout.NORTH);
        topCard.add(routeInfoLabel, BorderLayout.SOUTH);
        add(topCard, BorderLayout.NORTH);

        model = new DefaultTableModel(new String[]{"순번", "노선명", "방향", "출발 시각", "경유지", "운행 특이사항"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        table.getTableHeader().setFont(new Font("맑은 고딕", Font.BOLD, 12));
        table.getTableHeader().setReorderingAllowed(false);

        table.getColumnModel().getColumn(0).setPreferredWidth(48);
        table.getColumnModel().getColumn(0).setMaxWidth(60);
        table.getColumnModel().getColumn(1).setPreferredWidth(155);
        table.getColumnModel().getColumn(1).setMaxWidth(200);
        table.getColumnModel().getColumn(2).setPreferredWidth(60);
        table.getColumnModel().getColumn(2).setMaxWidth(75);
        table.getColumnModel().getColumn(3).setPreferredWidth(90);
        table.getColumnModel().getColumn(3).setMaxWidth(110);
        table.getColumnModel().getColumn(4).setPreferredWidth(490);
        table.getColumnModel().getColumn(5).setPreferredWidth(220);

        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        table.getColumnModel().getColumn(0).setCellRenderer(center);
        table.getColumnModel().getColumn(1).setCellRenderer(center);
        table.getColumnModel().getColumn(2).setCellRenderer(center);

        table.getColumnModel().getColumn(3).setCellRenderer(new StudentUnionTimeRenderer());

        table.getColumnModel().getColumn(4).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object val, boolean sel, boolean focus, int r, int c) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(t, val, sel, focus, r, c);
                lbl.setBorder(new EmptyBorder(0, 8, 0, 8));
                lbl.setToolTipText(val != null ? val.toString() : null);
                return lbl;
            }
        });

        table.getColumnModel().getColumn(5).setCellRenderer(new SpecialNoteRenderer());

        JPanel tableWrapper = new JPanel(new BorderLayout(0, 4));
        tableWrapper.setOpaque(false);
        tableWrapper.add(new JScrollPane(table), BorderLayout.CENTER);

        JLabel legend = new JLabel("※ 출발 시각의 노란색 음영 및 <시각> 표시(예: <13:40>)는 평일 하교 시 학생회관(주요 거점) 정류장에서 탑승 가능한 시간입니다.");
        legend.setFont(new Font("맑은 고딕", Font.PLAIN, 11));
        legend.setForeground(UNION_BROWN_FG);
        legend.setBorder(new EmptyBorder(2, 4, 2, 4));
        tableWrapper.add(legend, BorderLayout.SOUTH);

        add(tableWrapper, BorderLayout.CENTER);

        routeCombo.addActionListener(e -> {
            if (!suppressComboEvents) {
                loadAndApplyTimetable();
            }
        });
        dayTypeCombo.addActionListener(e -> {
            if (!suppressComboEvents) {
                loadAndApplyTimetable();
            }
        });

        // 시작 시 기존 DB 노선 + 저장된 data/custom_routes.csv 노선 함께 로드
        reloadRouteComboBox("천안아산역(KTX)");
        loadAndApplyTimetable();
    }

    private void reloadRouteComboBox(String preferredSelection) {
        suppressComboEvents = true;
        try {
            routeCombo.removeAllItems();
            for (String dbRoute : DEFAULT_DB_ROUTES) {
                routeCombo.addItem(dbRoute);
            }
            for (String csvRoute : CustomRouteCsvRepository.getCustomRouteNames()) {
                routeCombo.addItem(csvRoute);
            }
            if (preferredSelection != null) {
                for (int i = 0; i < routeCombo.getItemCount(); i++) {
                    if (routeCombo.getItemAt(i).equals(preferredSelection)) {
                        routeCombo.setSelectedIndex(i);
                        break;
                    }
                }
            }
        } finally {
            suppressComboEvents = false;
        }
    }

    private void onImportCsvClicked() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("타 대학 · 기업 셔틀 노선 CSV 파일 선택");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV 파일 (*.csv)", "csv"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

        try {
            Path selected = chooser.getSelectedFile().toPath();
            int importedCount = CustomRouteCsvRepository.importFromCsv(selected, true);
            if (importedCount > 0) {
                List<String> csvNames = CustomRouteCsvRepository.getCustomRouteNames();
                String latestRoute = csvNames.isEmpty() ? null : csvNames.get(csvNames.size() - 1);
                reloadRouteComboBox(latestRoute);
                loadAndApplyTimetable();
                JOptionPane.showMessageDialog(this,
                        "CSV 노선 시간표 " + importedCount + "건이 성공적으로 등록되었습니다.\n" +
                        "노선 선택 드롭다운에서 기존 DB 노선과 자유롭게 전환할 수 있습니다.",
                        "CSV 노선 불러오기 완료", JOptionPane.INFORMATION_MESSAGE);
            } else {
                JOptionPane.showMessageDialog(this,
                        "유효한 노선 행을 찾지 못했습니다.\n[샘플 CSV 양식 저장] 버튼으로 형식을 확인해 주세요.",
                        "CSV 형식 확인 필요", JOptionPane.WARNING_MESSAGE);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "CSV 파일을 읽는 중 오류가 발생했습니다: " + ex.getMessage(),
                    "오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onExportSampleCsvClicked() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("샘플 CSV 노선 양식 저장 위치 선택");
        chooser.setSelectedFile(new File("custom_shuttle_routes_sample.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

        try {
            CustomRouteCsvRepository.exportSampleTemplate(chooser.getSelectedFile().toPath());
            JOptionPane.showMessageDialog(this,
                    "샘플 CSV 양식이 저장되었습니다.\n엑셀로 열어 노선명·출발시각·정원·운영구분을 입력한 뒤 'CSV 노선 불러오기'로 적용하세요.",
                    "샘플 저장 완료", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "양식 저장 실패: " + ex.getMessage(), "오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onClearCsvClicked() {
        if (CustomRouteCsvRepository.getCustomRouteNames().isEmpty()) {
            JOptionPane.showMessageDialog(this, "초기화할 CSV 등록 노선이 없습니다.");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "CSV로 불러온 외부 노선을 모두 삭제하고 기존 DB 노선만 남기시겠습니까?",
                "CSV 노선 초기화", JOptionPane.YES_NO_OPTION);
        if (confirm == JOptionPane.YES_OPTION) {
            try {
                CustomRouteCsvRepository.clearAllCustomRoutes();
                reloadRouteComboBox("천안아산역(KTX)");
                loadAndApplyTimetable();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "초기화 오류: " + ex.getMessage(), "오류", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private static class StudentUnionTimeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(SwingConstants.CENTER);
            String text = (value != null) ? value.toString() : "";
            if (text.startsWith("<") && text.endsWith(">")) {
                c.setBackground(isSelected ? UNION_YELLOW_SEL : UNION_YELLOW_BG);
                c.setForeground(UNION_BROWN_FG);
                setFont(getFont().deriveFont(Font.BOLD));
            } else {
                c.setBackground(isSelected ? table.getSelectionBackground() : Color.WHITE);
                c.setForeground(new Color(30, 41, 59));
                setFont(getFont().deriveFont(Font.PLAIN));
            }
            return c;
        }
    }

    private static class SpecialNoteRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            lbl.setHorizontalAlignment(SwingConstants.CENTER);
            String text = (value != null) ? value.toString().trim() : "";
            lbl.setToolTipText(text.isEmpty() ? null : text);

            if (text.contains("2대 운행")) {
                lbl.setBackground(isSelected ? UNION_YELLOW_SEL : new Color(0xFEF08A));
                lbl.setForeground(UNION_BROWN_FG);
                lbl.setFont(lbl.getFont().deriveFont(Font.BOLD));
            } else if (text.contains("금(X)")) {
                lbl.setBackground(isSelected ? table.getSelectionBackground() : Color.WHITE);
                lbl.setForeground(ACCENT_RED);
                lbl.setFont(lbl.getFont().deriveFont(Font.BOLD));
            } else {
                lbl.setBackground(isSelected ? table.getSelectionBackground() : Color.WHITE);
                lbl.setForeground(new Color(51, 65, 85));
                lbl.setFont(lbl.getFont().deriveFont(Font.PLAIN));
            }
            return lbl;
        }
    }

    public void selectRouteByName(String keyword) {
        if (keyword == null) return;
        for (int i = 0; i < routeCombo.getItemCount(); i++) {
            String item = routeCombo.getItemAt(i);
            if (keyword.contains("온양") && item.contains("온양")) {
                routeCombo.setSelectedIndex(i);
                return;
            } else if (!keyword.contains("온양") && (keyword.contains("아산") || keyword.contains("탕정") || keyword.contains("KTX"))
                    && item.contains("KTX")) {
                routeCombo.setSelectedIndex(i);
                return;
            } else if (!keyword.contains("온양") && item.contains(keyword)) {
                routeCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    public void refreshDirectionDisplay() {
        loadAndApplyTimetable();
    }

    public void loadAndApplyTimetable() {
        String selectedRoute = (String) routeCombo.getSelectedItem();
        if (selectedRoute == null) selectedRoute = "천안아산역(KTX)";
        int dayIdx = dayTypeCombo.getSelectedIndex();
        String dayType = (dayIdx == 1) ? "SATURDAY" : (dayIdx == 2) ? "SUNDAY" : "WEEKDAY";

        Direction dir = (dirSupplier != null && dirSupplier.get() != null) ? dirSupplier.get() : Direction.TO_CAMPUS;
        String dirCode = dir.name();

        model.setRowCount(0);
        List<LocalTime> loadedSlots = new ArrayList<>();
        String pathText = Timetable.getRoutePathText(selectedRoute, dir);
        String durationText = Timetable.getDurationAndTrafficText(selectedRoute, dir);
        routeInfoLabel.setText("<html><b>경로:</b> " + pathText + "<br><b>운행 안내:</b> " + durationText + "</html>");

        // 0. 외부 CSV 커스텀 노선인 경우
        if (selectedRoute.startsWith("[CSV] ")) {
            List<LocalTime> csvTimes = CustomRouteCsvRepository.getDeparturesByDayCode(selectedRoute, dayType, dir);
            int idx = 1;
            DayOfWeek sampleDow = "SATURDAY".equals(dayType) ? DayOfWeek.SATURDAY
                    : "SUNDAY".equals(dayType) ? DayOfWeek.SUNDAY : DayOfWeek.MONDAY;
            String orgNote = CustomRouteCsvRepository.isCorporateMode(selectedRoute)
                    ? "기업·상시 통근 (정원 " + CustomRouteCsvRepository.getCapacity(selectedRoute) + "명)"
                    : "CSV 커스텀 노선 (정원 " + CustomRouteCsvRepository.getCapacity(selectedRoute) + "명)";

            for (LocalTime dep : csvTimes) {
                loadedSlots.add(dep);
                boolean isUnion = Timetable.isStudentUnionStop(selectedRoute, sampleDow, dep);
                String depDisplay = isUnion ? "<" + dep.format(HM) + ">" : dep.format(HM);
                model.addRow(new Object[]{idx++, selectedRoute, dir.label, depDisplay, pathText, orgNote});
            }

            if (loadedSlots.isEmpty()) {
                dbStatusLabel.setForeground(ACCENT_RED);
                dbStatusLabel.setText("CSV 노선: 선택한 요일/방향의 운행 데이터가 없습니다.");
            } else {
                dbStatusLabel.setForeground(new Color(0x0F766E));
                dbStatusLabel.setText("외부 CSV 노선 적용 완료 (" + loadedSlots.size() + "편 로드됨)");
            }

            Timetable.applyCustomRoute(selectedRoute, loadedSlots);
            if (onRouteChanged != null) onRouteChanged.run();
            return;
        }

        if (selectedRoute.contains("온양") && !"WEEKDAY".equals(dayType)) {
            dbStatusLabel.setForeground(ACCENT_RED);
            dbStatusLabel.setText("온양온천역/아산터미널 노선은 주말(토·일) 미운행입니다.");
            Timetable.applyCustomRoute(selectedRoute, loadedSlots);
            if (onRouteChanged != null) onRouteChanged.run();
            return;
        }

        // 1차 시도: RouteTimetableRepository DAO 스키마(campus_dep_time, station_dep_time)로 조회
        int matchedRouteId = resolveDbRouteId(selectedRoute);
        if (matchedRouteId > 0) {
            List<RouteTimetableRepository.ScheduleRow> rows = routeRepo.findSchedules(matchedRouteId, dayType);
            int idx = 1;
            for (RouteTimetableRepository.ScheduleRow r : rows) {
                LocalTime dep = (dir == Direction.FROM_CAMPUS) ? r.campusDep() : r.stationDep();
                if (dep == null) continue;
                loadedSlots.add(dep);
                boolean isUnion = (dir == Direction.FROM_CAMPUS) && "WEEKDAY".equals(dayType)
                        && Timetable.isStudentUnionStop(selectedRoute, DayOfWeek.MONDAY, dep);
                String depDisplay = isUnion ? "<" + dep.format(HM) + ">" : dep.format(HM);
                String note = (!r.friOperated() && "WEEKDAY".equals(dayType)) ? "금(X)" : buildSpecialNote(selectedRoute, dayType, dep, r.specialNote());
                model.addRow(new Object[]{idx++, selectedRoute, dir.label, depDisplay, pathText, note});
            }
        }

        // 2차 시도: dep_time 컬럼 스키마 DB 조회
        if (loadedSlots.isEmpty()) {
            try (Connection conn = DBConfig.getConnection();
                 PreparedStatement ps = buildLegacyQuery(conn, selectedRoute, dayType, dirCode);
                 ResultSet rs = ps.executeQuery()) {
                int idx = 1;
                while (rs.next()) {
                    LocalTime dep = rs.getTime("dep_time").toLocalTime();
                    boolean dbUnion = rs.getBoolean("student_union_stop");
                    boolean isUnion = (dir == Direction.FROM_CAMPUS) && "WEEKDAY".equals(dayType)
                            && (dbUnion || Timetable.isStudentUnionStop(selectedRoute, DayOfWeek.MONDAY, dep));
                    String note = rs.getString("note");
                    loadedSlots.add(dep);

                    String depDisplay = isUnion ? "<" + dep.format(HM) + ">" : dep.format(HM);
                    String specialNote = buildSpecialNote(selectedRoute, dayType, dep, note);

                    model.addRow(new Object[]{
                            idx++,
                            selectedRoute,
                            dir.label,
                            depDisplay,
                            pathText,
                            specialNote
                    });
                }
            } catch (SQLException ignored) {
            }
        }

        if (loadedSlots.isEmpty()) {
            dbStatusLabel.setForeground(ACCENT_RED);
            dbStatusLabel.setText("DB 미연결 또는 데이터 없음 (내장 표준 시간표 자동 적용)");
            populateFallbackTable(selectedRoute, dayType, dir, pathText, loadedSlots);
        } else {
            dbStatusLabel.setForeground(PRIMARY_TEAL);
            dbStatusLabel.setText("MySQL DB 연동 완료 (" + loadedSlots.size() + "편 로드됨)");
        }

        Timetable.applyCustomRoute(selectedRoute, loadedSlots);
        if (onRouteChanged != null) {
            onRouteChanged.run();
        }
    }

    private int resolveDbRouteId(String selectedRoute) {
        for (RouteTimetableRepository.RouteInfo info : routeRepo.findAllRoutes()) {
            String name = info.routeName();
            if (selectedRoute.contains("온양") && name.contains("온양")) return info.routeId();
            if (!selectedRoute.contains("온양") && selectedRoute.contains("KTX") && (name.contains("KTX") || name.contains("아산"))) return info.routeId();
            if (!selectedRoute.contains("온양") && selectedRoute.contains("터미널") && name.contains("터미널") && !name.contains("온양")) return info.routeId();
            if (selectedRoute.contains("천안역") && name.contains("천안역")) return info.routeId();
        }
        return -1;
    }

    private PreparedStatement buildLegacyQuery(Connection conn, String selectedRoute, String dayType, String dirCode) throws SQLException {
        String sql;
        String keyword;
        if (selectedRoute.contains("온양")) {
            sql = "SELECT t.dep_time, t.student_union_stop, t.note FROM shuttle_timetable t JOIN shuttle_route r ON t.route_id = r.route_id WHERE r.route_name LIKE ? AND t.day_type = ? AND t.direction = ? ORDER BY t.dep_time ASC";
            keyword = "%온양%";
        } else if (selectedRoute.contains("천안역")) {
            sql = "SELECT t.dep_time, t.student_union_stop, t.note FROM shuttle_timetable t JOIN shuttle_route r ON t.route_id = r.route_id WHERE r.route_name LIKE ? AND t.day_type = ? AND t.direction = ? ORDER BY t.dep_time ASC";
            keyword = "%천안역%";
        } else if (selectedRoute.contains("터미널")) {
            sql = "SELECT t.dep_time, t.student_union_stop, t.note FROM shuttle_timetable t JOIN shuttle_route r ON t.route_id = r.route_id WHERE r.route_name LIKE ? AND r.route_name NOT LIKE '%온양%' AND t.day_type = ? AND t.direction = ? ORDER BY t.dep_time ASC";
            keyword = "%터미널%";
        } else {
            sql = "SELECT t.dep_time, t.student_union_stop, t.note FROM shuttle_timetable t JOIN shuttle_route r ON t.route_id = r.route_id WHERE r.route_name LIKE ? AND r.route_name NOT LIKE '%온양%' AND t.day_type = ? AND t.direction = ? ORDER BY t.dep_time ASC";
            keyword = "%아산%";
        }
        PreparedStatement ps = conn.prepareStatement(sql);
        ps.setString(1, keyword);
        ps.setString(2, dayType);
        ps.setString(3, dirCode);
        return ps;
    }

    private String buildSpecialNote(String routeName, String dayType, LocalTime dep, String dbNote) {
        if ("WEEKDAY".equals(dayType) && routeName.contains("KTX")) {
            String ktxNote = Timetable.getKtxSpecialNote(dep);
            if (!ktxNote.isEmpty()) return ktxNote;
        }
        String clean = (dbNote != null) ? dbNote.trim() : "";
        if ("학생회관 정차".equals(clean)) return "";
        return clean;
    }

    private void populateFallbackTable(String routeName, String dayType, Direction dir, String pathText, List<LocalTime> slotsOut) {
        int idx = 1;
        if ("SATURDAY".equals(dayType) || "SUNDAY".equals(dayType)) {
            LocalTime[] times;
            if (routeName.contains("천안역")) {
                if ("SUNDAY".equals(dayType)) {
                    times = (dir == Direction.TO_CAMPUS)
                            ? new LocalTime[]{LocalTime.of(9, 30), LocalTime.of(12, 30), LocalTime.of(16, 30), LocalTime.of(18, 40), LocalTime.of(19, 30)}
                            : new LocalTime[]{LocalTime.of(9, 0), LocalTime.of(12, 0), LocalTime.of(16, 0), LocalTime.of(18, 10), LocalTime.of(19, 0)};
                } else {
                    times = (dir == Direction.TO_CAMPUS)
                            ? new LocalTime[]{LocalTime.of(8, 30), LocalTime.of(12, 30), LocalTime.of(16, 30), LocalTime.of(18, 40)}
                            : new LocalTime[]{LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(16, 0), LocalTime.of(18, 10)};
                }
            } else if (routeName.contains("터미널") && !routeName.contains("온양")) {
                if ("SUNDAY".equals(dayType)) {
                    times = (dir == Direction.TO_CAMPUS)
                            ? new LocalTime[]{LocalTime.of(9, 30), LocalTime.of(12, 30), LocalTime.of(16, 30), LocalTime.of(18, 30), LocalTime.of(20, 0)}
                            : new LocalTime[]{LocalTime.of(9, 0), LocalTime.of(12, 0), LocalTime.of(16, 0), LocalTime.of(18, 0), LocalTime.of(19, 30)};
                } else {
                    times = (dir == Direction.TO_CAMPUS)
                            ? new LocalTime[]{LocalTime.of(8, 30), LocalTime.of(12, 30), LocalTime.of(16, 30), LocalTime.of(18, 30)}
                            : new LocalTime[]{LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(16, 0), LocalTime.of(18, 0)};
                }
            } else {
                if ("SUNDAY".equals(dayType)) {
                    times = (dir == Direction.TO_CAMPUS)
                            ? new LocalTime[]{LocalTime.of(9, 20), LocalTime.of(12, 20), LocalTime.of(16, 30), LocalTime.of(18, 40), LocalTime.of(19, 30), LocalTime.of(20, 20)}
                            : new LocalTime[]{LocalTime.of(9, 0), LocalTime.of(12, 0), LocalTime.of(16, 10), LocalTime.of(18, 20), LocalTime.of(19, 10), LocalTime.of(20, 0)};
                } else {
                    times = (dir == Direction.TO_CAMPUS)
                            ? new LocalTime[]{LocalTime.of(8, 20), LocalTime.of(12, 20), LocalTime.of(16, 30), LocalTime.of(18, 40)}
                            : new LocalTime[]{LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(16, 10), LocalTime.of(18, 20)};
                }
            }

            String dayNote = "SUNDAY".equals(dayType) ? "일요일 운행" : "토요일 운행";
            for (LocalTime t : times) {
                slotsOut.add(t);
                model.addRow(new Object[]{idx++, routeName, dir.label, t.format(HM), pathText, dayNote});
            }
            return;
        }

        if (routeName.contains("KTX")) {
            LocalTime[] ktxTimes = (dir == Direction.FROM_CAMPUS)
                    ? new LocalTime[]{
                            LocalTime.of(8, 35), LocalTime.of(8, 40), LocalTime.of(8, 45), LocalTime.of(8, 50),
                            LocalTime.of(8, 55), LocalTime.of(9, 0), LocalTime.of(9, 5), LocalTime.of(9, 10),
                            LocalTime.of(9, 15), LocalTime.of(9, 30), LocalTime.of(9, 50), LocalTime.of(10, 20),
                            LocalTime.of(10, 30), LocalTime.of(10, 45), LocalTime.of(10, 55), LocalTime.of(11, 25),
                            LocalTime.of(11, 45), LocalTime.of(12, 15), LocalTime.of(12, 35), LocalTime.of(13, 10),
                            LocalTime.of(13, 40), LocalTime.of(13, 50), LocalTime.of(14, 40), LocalTime.of(14, 50),
                            LocalTime.of(15, 30), LocalTime.of(15, 35), LocalTime.of(15, 40), LocalTime.of(15, 50),
                            LocalTime.of(16, 30), LocalTime.of(16, 40), LocalTime.of(16, 50), LocalTime.of(17, 0),
                            LocalTime.of(17, 30), LocalTime.of(17, 40), LocalTime.of(17, 50), LocalTime.of(18, 15),
                            LocalTime.of(18, 35), LocalTime.of(18, 45), LocalTime.of(19, 45), LocalTime.of(20, 45),
                            LocalTime.of(21, 15)
                    }
                    : new LocalTime[]{
                            LocalTime.of(8, 50), LocalTime.of(8, 55), LocalTime.of(9, 0), LocalTime.of(9, 5),
                            LocalTime.of(9, 10), LocalTime.of(9, 15), LocalTime.of(9, 20), LocalTime.of(9, 25),
                            LocalTime.of(9, 30), LocalTime.of(9, 50), LocalTime.of(10, 10), LocalTime.of(10, 40),
                            LocalTime.of(10, 50), LocalTime.of(11, 5), LocalTime.of(11, 15), LocalTime.of(11, 45),
                            LocalTime.of(12, 5), LocalTime.of(12, 35), LocalTime.of(12, 55), LocalTime.of(13, 30),
                            LocalTime.of(14, 0), LocalTime.of(14, 10), LocalTime.of(15, 0), LocalTime.of(15, 10),
                            LocalTime.of(15, 50), LocalTime.of(15, 55), LocalTime.of(16, 0), LocalTime.of(16, 10),
                            LocalTime.of(16, 50), LocalTime.of(17, 0), LocalTime.of(17, 10), LocalTime.of(17, 20),
                            LocalTime.of(17, 50), LocalTime.of(18, 0), LocalTime.of(18, 10), LocalTime.of(18, 35),
                            LocalTime.of(18, 55), LocalTime.of(19, 5), LocalTime.of(20, 5), LocalTime.of(21, 5),
                            LocalTime.of(21, 35)
                    };

            for (LocalTime t : ktxTimes) {
                slotsOut.add(t);
                boolean union = (dir == Direction.FROM_CAMPUS)
                        && Timetable.isStudentUnionStop(routeName, DayOfWeek.MONDAY, t);
                LocalTime ktxRefTime = (dir == Direction.FROM_CAMPUS) ? t : t.minusMinutes(15);
                String note = Timetable.getKtxSpecialNote(ktxRefTime);

                model.addRow(new Object[]{
                        idx++,
                        routeName,
                        dir.label,
                        union ? "<" + t.format(HM) + ">" : t.format(HM),
                        pathText,
                        note
                });
            }
            return;
        }

        for (int h = 8; h <= 21; h++) {
            LocalTime t = LocalTime.of(h, routeName.contains("온양") ? 30 : 10);
            slotsOut.add(t);
            boolean union = (dir == Direction.FROM_CAMPUS)
                    && Timetable.isStudentUnionStop(routeName, DayOfWeek.MONDAY, t);
            model.addRow(new Object[]{
                    idx++,
                    routeName,
                    dir.label,
                    union ? "<" + t.format(HM) + ">" : t.format(HM),
                    pathText,
                    ""
            });
        }
    }
}