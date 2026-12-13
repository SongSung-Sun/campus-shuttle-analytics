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
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

// 과거 탑승 이력 조회(DB/기본 시뮬레이션) 및 외부 실측 집계 데이터(CSV) 불러오기·예측 반영 패널
public class HistoryPanel extends JPanel {

    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_BLUE = new Color(0x1D4ED8);
    private static final Color BG_LIGHT = new Color(0xF6F8FA);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final HistoryRepository repository;
    private final Runnable onDataImported;

    private final DefaultTableModel model;
    private final JLabel dataSourceStatusLabel = new JLabel("현재 적용 데이터: 기본 시뮬레이션 이력 데이터 (AI 학습 기준)");
    private final JLabel summaryStatsLabel = new JLabel();

    // CSV에서 불러온 실측 집계 평균 수요 (키: "노선명_방향_HH:mm" 및 "방향_HH:mm")
    private static final Map<String, Double> importedAggregatedMap = new HashMap<>();

    public HistoryPanel(HistoryRepository repository) {
        this(repository, null);
    }

    public HistoryPanel(HistoryRepository repository, Runnable onDataImported) {
        this.repository = repository;
        this.onDataImported = onDataImported;

        setLayout(new BorderLayout(10, 10));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(12, 16, 12, 16));

        JPanel topCard = new JPanel(new BorderLayout(8, 8));
        topCard.setBackground(Color.WHITE);
        topCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(12, 16, 12, 16)
        ));

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        btnBar.setOpaque(false);

        JButton importCsvBtn = new JButton("📂 이력 데이터(CSV) 불러오기 및 적용");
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

        JButton resetBtn = new JButton("기본 데이터 복원");
        resetBtn.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        resetBtn.setFocusPainted(false);
        resetBtn.setPreferredSize(new Dimension(130, 34));
        resetBtn.addActionListener(e -> resetToSimulatedData());

        btnBar.add(importCsvBtn);
        btnBar.add(templateBtn);
        btnBar.add(resetBtn);

        dataSourceStatusLabel.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        dataSourceStatusLabel.setForeground(PRIMARY_TEAL);

        JLabel guideLabel = new JLabel(
                "<html>※ CSV 컬럼 형식: <b>일자(YYYY-MM-DD), 출발시각(HH:mm), 방향(등교/하교 또는 TO_CAMPUS/FROM_CAMPUS), 탑승인원(명), 노선명(선택)</b> — 불러오기 즉시 예측에 반영됩니다.</html>"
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

        model = new DefaultTableModel(
                new String[]{"순번", "운행 일자", "출발 시각", "운행 방향", "노선명", "집계 탑승인원", "정원 대비 탑승률", "데이터 출처"}, 0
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

        summaryStatsLabel.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        summaryStatsLabel.setForeground(new Color(30, 41, 59));
        summaryStatsLabel.setBorder(new EmptyBorder(4, 4, 2, 4));
        add(summaryStatsLabel, BorderLayout.SOUTH);

        reloadTable();
    }

    private void importCsvFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("셔틀 탑승 이력 데이터(CSV) 선택");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV 데이터 파일 (*.csv, *.txt)", "csv", "txt"));

        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File file = chooser.getSelectedFile();
        List<Object[]> loadedRows = new ArrayList<>();
        Map<String, List<Integer>> bucketMap = new HashMap<>();
        Set<String> loadedRoutes = new LinkedHashSet<>();
        int cap = Timetable.CAPACITY;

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
                String routeKey = routeName + "_" + dir.name() + "_" + lt.format(HM);
                String fallbackKey = dir.name() + "_" + lt.format(HM);

                bucketMap.computeIfAbsent(routeKey, k -> new ArrayList<>()).add(count);
                bucketMap.computeIfAbsent(fallbackKey, k -> new ArrayList<>()).add(count);
                loadedRoutes.add(routeName);

                int pct = (int) Math.round((count * 100.0) / cap);
                loadedRows.add(new Object[]{
                        idx++,
                        dateStr,
                        lt.format(HM),
                        dir.label,
                        routeName,
                        count + "명 / " + cap + "명",
                        pct + "%",
                        "외부 CSV 이력 (" + file.getName() + ")"
                });
            }

            if (loadedRows.isEmpty()) {
                JOptionPane.showMessageDialog(this,
                        "유효한 데이터 행을 찾지 못했습니다.\n형식 예시: 2026-12-03,08:30,등교,44,아산/탕정역",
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
            dataSourceStatusLabel.setText("현재 적용 데이터: 외부 CSV 실측 이력 [" + file.getName() + "] (" + loadedRoutes.size() + "개 노선 · " + loadedRows.size() + "건 반영됨)");
            summaryStatsLabel.setText("총 " + loadedRows.size() + "건의 CSV 탑승 이력이 로드되었으며, 시간대별 평균 수요가 AI 예측 엔진에 실시간 반영되었습니다.");

            if (onDataImported != null) {
                onDataImported.run();
            }

            JOptionPane.showMessageDialog(this,
                    "총 " + loadedRows.size() + "건의 CSV 이력 데이터가 성공적으로 적용되었습니다!\n[실시간 혼잡도] 및 [시간대별 예측] 탭에 즉시 반영됩니다.",
                    "데이터 적용 완료", JOptionPane.INFORMATION_MESSAGE);

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "CSV 파일을 읽는 중 오류가 발생했습니다: " + ex.getMessage(),
                    "파일 오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void exportTemplateCsv() {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("shuttle_history_template.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File out = chooser.getSelectedFile();
        try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8))) {
            pw.print('\uFEFF');
            pw.println("운행일자,출발시각,방향,집계탑승인원,노선명");
            pw.println("2026-12-01,08:30,등교,43,아산/탕정역");
            pw.println("2026-12-01,08:45,등교,45,천안아산역(KTX)");
            pw.println("2026-12-01,17:30,하교,41,아산/탕정역");
            pw.println("2026-12-01,18:15,하교,44,천안터미널");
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
        dataSourceStatusLabel.setText("현재 적용 데이터: 기본 시뮬레이션 이력 데이터 (AI 학습 기준)");
        reloadTable();
        if (onDataImported != null) {
            onDataImported.run();
        }
    }

    public static Double getImportedDemand(String routeName, Direction dir, LocalTime time) {
        if (dir == null || time == null || importedAggregatedMap.isEmpty()) return null;
        String hmStr = time.format(HM);
        if (routeName != null && !routeName.isBlank()) {
            Double exact = importedAggregatedMap.get(routeName.trim() + "_" + dir.name() + "_" + hmStr);
            if (exact != null) return exact;
        }
        return importedAggregatedMap.get(dir.name() + "_" + hmStr);
    }

    public void reloadTable() {
        if (!importedAggregatedMap.isEmpty()) {
            return;
        }
        model.setRowCount(0);
        List<UsageRecord> all = repository.all();
        int cap = Timetable.CAPACITY;
        int limit = Math.min(200, all.size());
        for (int i = 0; i < limit; i++) {
            UsageRecord r = all.get(all.size() - 1 - i);
            int pct = (int) Math.round(r.ratio() * 100.0);
            model.addRow(new Object[]{
                    i + 1,
                    r.date().toString(),
                    r.time().format(HM),
                    r.dir().label,
                    r.routeName(),
                    r.demand() + "명 / " + cap + "명",
                    pct + "%",
                    "기본 시뮬레이션 이력 (" + r.weather().label + ")"
            });
        }
        summaryStatsLabel.setText("총 " + all.size() + "건 중 최근 " + limit + "건 표시 중 — 상단 [이력 데이터(CSV) 불러오기 및 적용] 버튼으로 CSV 파일을 바로 반영할 수 있습니다.");
    }
}