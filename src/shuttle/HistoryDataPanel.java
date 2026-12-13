package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;

// 통합 탑승 이력 관리 패널 (외부 CSV 집계 업로드 + 누적 탑승 이력 조회/수동 추가)
public class HistoryDataPanel extends JPanel {

    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color ACCENT_BLUE = new Color(0x1D4ED8);
    private static final Color BG_LIGHT = new Color(0xF6F8FA);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final HistoryRepository historyRepo;
    private final Predictor predictor;
    private final Runnable onDataChanged;

    private final DefaultTableModel model;
    private final JLabel dataSourceStatusLabel = new JLabel("현재 적용 데이터: 누적 이력 저장소 및 AI 시뮬레이션 기준");
    private final JLabel summaryStatsLabel = new JLabel();

    // 수동 이력 추가 입력 컴포넌트
    private final JSpinner yearSpinner;
    private final JSpinner monthSpinner;
    private final JSpinner daySpinner;
    private final JSpinner timeSpinner;
    private final JComboBox<Direction> dirCombo = new JComboBox<>(Direction.values());
    private final JSpinner demandSpinner = new JSpinner(new SpinnerNumberModel(25, 0, 120, 1));
    private final JComboBox<Weather> weatherCombo = new JComboBox<>(Weather.values());

    private static final Map<String, Double> importedAggregatedMap = new HashMap<>();

    public HistoryDataPanel(HistoryRepository historyRepo, Predictor predictor, Runnable onDataChanged) {
        this.historyRepo = historyRepo;
        this.predictor = predictor;
        this.onDataChanged = onDataChanged;

        setLayout(new BorderLayout(10, 10));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        LocalDate today = LocalDate.now();
        int maxDay = YearMonth.of(today.getYear(), today.getMonthValue()).lengthOfMonth();
        yearSpinner = new JSpinner(new SpinnerNumberModel(today.getYear(), 2024, 2030, 1));
        yearSpinner.setEditor(new JSpinner.NumberEditor(yearSpinner, "#"));
        monthSpinner = new JSpinner(new SpinnerNumberModel(today.getMonthValue(), 1, 12, 1));
        daySpinner = new JSpinner(new SpinnerNumberModel(today.getDayOfMonth(), 1, maxDay, 1));
        monthSpinner.addChangeListener(e -> {
            int y = (Integer) yearSpinner.getValue();
            int m = (Integer) monthSpinner.getValue();
            SpinnerNumberModel sm = (SpinnerNumberModel) daySpinner.getModel();
            sm.setMaximum(YearMonth.of(y, m).lengthOfMonth());
            sm.setValue(1);
        });

        timeSpinner = new JSpinner(new SpinnerDateModel(new Date(), null, null, Calendar.MINUTE));
        timeSpinner.setEditor(new JSpinner.DateEditor(timeSpinner, "HH:mm"));

        // 1. 상단 카드: CSV 불러오기 / 양식 내보내기 / 기본 데이터 복원
        JPanel topCard = new JPanel(new BorderLayout(8, 8));
        topCard.setBackground(Color.WHITE);
        topCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(12, 16, 12, 16)
        ));

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        btnBar.setOpaque(false);

        JButton importCsvBtn = new JButton("📂 집계 데이터(CSV) 불러오기 및 적용");
        importCsvBtn.setBackground(ACCENT_BLUE);
        importCsvBtn.setForeground(Color.WHITE);
        importCsvBtn.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        importCsvBtn.setFocusPainted(false);
        importCsvBtn.setPreferredSize(new Dimension(265, 34));
        importCsvBtn.addActionListener(e -> importCsvFile());

        JButton templateBtn = new JButton("📄 표준 CSV 양식 내보내기");
        templateBtn.setBackground(PRIMARY_TEAL);
        templateBtn.setForeground(Color.WHITE);
        templateBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        templateBtn.setFocusPainted(false);
        templateBtn.setPreferredSize(new Dimension(190, 34));
        templateBtn.addActionListener(e -> exportTemplateCsv());

        JButton resetBtn = new JButton("기본 누적 이력 보기");
        resetBtn.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        resetBtn.setFocusPainted(false);
        resetBtn.setPreferredSize(new Dimension(145, 34));
        resetBtn.addActionListener(e -> resetToSimulatedData());

        btnBar.add(importCsvBtn);
        btnBar.add(templateBtn);
        btnBar.add(resetBtn);

        dataSourceStatusLabel.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        dataSourceStatusLabel.setForeground(PRIMARY_TEAL);

        JLabel guideLabel = new JLabel(
                "<html>※ 외부 CSV 컬럼 형식: <b>일자(YYYY-MM-DD), 출발시각(HH:mm), 방향(등교/하교), 집계탑승인원(명)</b> — 업로드 또는 하단 수동 추가 즉시 AI 수요 예측에 반영됩니다.</html>"
        );
        guideLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 11));
        guideLabel.setForeground(new Color(71, 85, 105));

        JPanel infoBox = new JPanel(new GridLayout(2, 1, 2, 2));
        infoBox.setOpaque(false);
        infoBox.add(dataSourceStatusLabel);
        infoBox.add(guideLabel);

        topCard.add(btnBar, BorderLayout.NORTH);
        topCard.add(infoBox, BorderLayout.SOUTH);
        add(topCard, BorderLayout.NORTH);

        // 2. 중앙 테이블: 외부 CSV 집계 + 누적 탑승 이력 통합 표시
        model = new DefaultTableModel(
                new String[]{"순번", "운행 일자", "출발 시각", "운행 방향", "노선명", "탑승 인원", "정원 대비 탑승률", "날씨 / 출처"}, 0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        JTable table = new JTable(model);
        table.setRowHeight(26);
        table.getTableHeader().setFont(new Font("맑은 고딕", Font.BOLD, 12));

        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(center);
        }

        add(new JScrollPane(table), BorderLayout.CENTER);

        // 3. 하단: 통계 요약 + 수동 탑승 이력 추가 바
        JPanel bottomWrapper = new JPanel(new BorderLayout(0, 6));
        bottomWrapper.setOpaque(false);

        summaryStatsLabel.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        summaryStatsLabel.setForeground(new Color(30, 41, 59));
        summaryStatsLabel.setBorder(new EmptyBorder(2, 4, 2, 4));
        bottomWrapper.add(summaryStatsLabel, BorderLayout.NORTH);

        JPanel addCard = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        addCard.setBackground(Color.WHITE);
        addCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, ACCENT_RED),
                new EmptyBorder(4, 10, 4, 10)
        ));

        JLabel addTitle = new JLabel("[누적 이력 수동 추가]");
        addTitle.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        addTitle.setForeground(ACCENT_RED);

        JButton addBtn = new JButton("이력 기록 추가");
        addBtn.setBackground(ACCENT_RED);
        addBtn.setForeground(Color.WHITE);
        addBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        addBtn.setFocusPainted(false);
        addBtn.addActionListener(e -> addManualRecord());

        addCard.add(addTitle);
        addCard.add(yearSpinner);
        addCard.add(new JLabel("년"));
        addCard.add(monthSpinner);
        addCard.add(new JLabel("월"));
        addCard.add(daySpinner);
        addCard.add(new JLabel("일"));
        addCard.add(timeSpinner);
        addCard.add(dirCombo);
        addCard.add(new JLabel("인원"));
        addCard.add(demandSpinner);
        addCard.add(new JLabel("명 / 날씨"));
        addCard.add(weatherCombo);
        addCard.add(addBtn);

        bottomWrapper.add(addCard, BorderLayout.SOUTH);
        add(bottomWrapper, BorderLayout.SOUTH);

        reloadTable();
    }

    private void addManualRecord() {
        int y = (Integer) yearSpinner.getValue();
        int m = (Integer) monthSpinner.getValue();
        int d = (Integer) daySpinner.getValue();
        LocalDate date = LocalDate.of(y, m, d);

        Date tv = (Date) timeSpinner.getValue();
        LocalTime time = tv.toInstant().atZone(ZoneId.systemDefault()).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        Direction dir = (Direction) dirCombo.getSelectedItem();
        int demand = (Integer) demandSpinner.getValue();
        Weather wx = (Weather) weatherCombo.getSelectedItem();

        if (historyRepo != null) {
            historyRepo.add(new UsageRecord(date, time, dir, demand, Timetable.CAPACITY, wx, Timetable.getActiveRouteName()));
        }
        importedAggregatedMap.clear();
        dataSourceStatusLabel.setForeground(PRIMARY_TEAL);
        dataSourceStatusLabel.setText("현재 적용 데이터: 누적 탑승 이력 저장소 (신규 기록 반영 완료)");
        reloadTable();
        if (onDataChanged != null) {
            onDataChanged.run();
        }
    }

    private void importCsvFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("집계된 셔틀 탑승 이력 데이터(CSV) 선택");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV 데이터 파일 (*.csv, *.txt)", "csv", "txt"));

        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File file = chooser.getSelectedFile();
        List<Object[]> loadedRows = new ArrayList<>();
        Map<String, List<Integer>> bucketMap = new HashMap<>();
        int cap = CampusConfig.getBusCapacity();

        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int idx = 1;
            while ((line = br.readLine()) != null) {
                line = line.replace("\uFEFF", "").trim();
                if (line.isEmpty() || line.startsWith("#") || line.contains("일자") || line.contains("date")) {
                    continue;
                }
                String[] parts = line.split(",");
                if (parts.length < 4) continue;

                String dateStr = parts[0].trim();
                String timeStr = parts[1].trim();
                String dirRaw = parts[2].trim();
                int count = Integer.parseInt(parts[3].trim());
                String routeName = (parts.length >= 5 && !parts[4].trim().isEmpty())
                        ? parts[4].trim()
                        : Timetable.getActiveRouteName();

                Direction dir = (dirRaw.contains("하교") || dirRaw.contains("퇴근") || "FROM_CAMPUS".equalsIgnoreCase(dirRaw))
                        ? Direction.FROM_CAMPUS : Direction.TO_CAMPUS;

                LocalTime lt = LocalTime.parse(timeStr.length() == 4 ? "0" + timeStr : timeStr, HM);
                String key = dir.name() + "_" + lt.format(HM);
                bucketMap.computeIfAbsent(key, k -> new ArrayList<>()).add(count);

                int pct = (int) Math.round((count * 100.0) / cap);
                loadedRows.add(new Object[]{
                        idx++,
                        dateStr,
                        lt.format(HM),
                        dir.label,
                        routeName,
                        count + "명 / " + cap + "명",
                        pct + "%",
                        "외부 CSV 집계 (" + file.getName() + ")"
                });
            }

            if (loadedRows.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                        "유효한 데이터 행을 찾지 못했습니다.\n형식 예시: 2026-12-07,08:30,등교,38",
                        "CSV 형식 확인", JOptionPane.WARNING_MESSAGE);
                return;
            }

            importedAggregatedMap.clear();
            for (Map.Entry<String, List<Integer>> entry : bucketMap.entrySet()) {
                double avg = entry.getValue().stream().mapToInt(Integer::intValue).average().orElse(0.0);
                importedAggregatedMap.put(entry.getKey(), avg);
            }

            model.setRowCount(0);
            for (Object[] r : loadedRows) {
                model.addRow(r);
            }

            dataSourceStatusLabel.setForeground(ACCENT_BLUE);
            dataSourceStatusLabel.setText("현재 적용 데이터: 외부 CSV 실측 집계 데이터 [" + file.getName() + "] (" + loadedRows.size() + "건 반영됨)");
            summaryStatsLabel.setText("총 " + loadedRows.size() + "건의 실측 집계 레코드가 로드되었으며, 시간대별 평균 수요가 AI 예측 엔진에 실시간 반영되었습니다.");

            if (onDataChanged != null) {
                onDataChanged.run();
            }

            JOptionPane.showMessageDialog(this,
                    "총 " + loadedRows.size() + "건의 CSV 집계 데이터가 성공적으로 적용되었습니다!\n[실시간 혼잡도] 및 [시간대별 예측] 탭에 즉시 반영됩니다.",
                    "데이터 적용 완료", JOptionPane.INFORMATION_MESSAGE);

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "CSV 파일을 읽는 중 오류가 발생했습니다: " + ex.getMessage(),
                    "파일 오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void exportTemplateCsv() {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("shuttle_aggregated_template.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File out = chooser.getSelectedFile();
        try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8))) {
            pw.print('\uFEFF');
            pw.println("운행일자,출발시각,방향,집계탑승인원,노선명");
            pw.println("2026-12-01,08:30,등교,42,천안아산역(KTX)");
            pw.println("2026-12-01,08:45,등교,45,천안아산역(KTX)");
            pw.println("2026-12-01,17:30,하교,39,천안아산역(KTX)");
            pw.println("2026-12-01,18:15,하교,44,천안아산역(KTX)");
            JOptionPane.showMessageDialog(this,
                    "표준 CSV 양식이 저장되었습니다:\n" + out.getAbsolutePath(),
                    "양식 저장 완료", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "저장 실패: " + ex.getMessage(), "오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void resetToSimulatedData() {
        importedAggregatedMap.clear();
        dataSourceStatusLabel.setForeground(PRIMARY_TEAL);
        dataSourceStatusLabel.setText("현재 적용 데이터: 누적 이력 저장소 및 AI 시뮬레이션 기준");
        reloadTable();
        if (onDataChanged != null) {
            onDataChanged.run();
        }
    }

    public static Double getImportedDemand(Direction dir, LocalTime time) {
        if (dir == null || time == null || importedAggregatedMap.isEmpty()) return null;
        String key = dir.name() + "_" + time.format(HM);
        return importedAggregatedMap.get(key);
    }

    public void reloadTable() {
        if (!importedAggregatedMap.isEmpty()) {
            return;
        }
        model.setRowCount(0);
        int cap = CampusConfig.getBusCapacity();

        if (historyRepo != null && !historyRepo.all().isEmpty()) {
            List<UsageRecord> list = new ArrayList<>(historyRepo.all());
            list.sort(Comparator.comparing(UsageRecord::date).thenComparing(UsageRecord::time).reversed());
            int limit = Math.min(list.size(), 300);
            for (int i = 0; i < limit; i++) {
                UsageRecord r = list.get(i);
                int pct = (int) Math.round(r.ratio() * 100.0);
                model.addRow(new Object[]{
                        i + 1,
                        r.date().toString(),
                        r.time().format(HM),
                        r.dir().label,
                        r.routeName() != null ? r.routeName() : Timetable.getActiveRouteName(),
                        r.demand() + "명 / " + r.capacity() + "명",
                        pct + "%",
                        r.weather().label + " · 누적CSV"
                });
            }
            summaryStatsLabel.setText("누적 이력 총 " + list.size() + "건 중 최근 " + limit + "건 표시 중 (상단 버튼으로 외부 CSV 일괄 적용 또는 하단 수동 추가 가능)");
            return;
        }

        String route = Timetable.getActiveRouteName();
        LocalDate baseDate = LocalDate.now().minusDays(1);
        LocalTime[] sampleTimes = {
                LocalTime.of(8, 35), LocalTime.of(8, 45), LocalTime.of(9, 0),
                LocalTime.of(13, 40), LocalTime.of(15, 30), LocalTime.of(17, 30), LocalTime.of(18, 15)
        };

        int idx = 1;
        for (LocalTime t : sampleTimes) {
            Direction d = t.getHour() < 12 ? Direction.TO_CAMPUS : Direction.FROM_CAMPUS;
            int est = (int) Math.round(predictor.predict(baseDate, t, d).map(Predictor.Prediction::demand).orElse(22.0));
            int pct = (int) Math.round((est * 100.0) / cap);
            model.addRow(new Object[]{
                    idx++,
                    baseDate.toString(),
                    t.format(HM),
                    d.label,
                    route,
                    est + "명 / " + cap + "명",
                    pct + "%",
                    "AI 시뮬레이션 기준 데이터"
            });
        }
        summaryStatsLabel.setText("기본 시뮬레이션 데이터 " + (idx - 1) + "건 표시 중");
    }
}