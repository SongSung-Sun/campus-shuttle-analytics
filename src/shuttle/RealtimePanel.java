package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

// AI 셔틀 비서 + 즐겨찾기 시간대 급등 알림 + 혼잡 사전 알림 통합 패널
public class RealtimePanel extends JPanel {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color PRIMARY_TEAL_DARK = new Color(0x00525E);
    private static final Color BG_LIGHT = new Color(0xF7F9FA);

    private static final Region ASAN_REGION = new Region("충청남도 아산시", 60, 110);
    private static final Path FAVORITES_FILE = Path.of("data", "favorites.csv");

    private final SimulationClock clock;
    private final Predictor predictor;
    private final AlertManager alerts;
    private final DefaultListModel<String> logModel;
    private final Runnable onTestAlert;

    private final ShuttleLlmClient llmClient = new ShuttleLlmClient();
    private final KmaWeatherService kmaWeather = new KmaWeatherService(ASAN_REGION, new WeatherService.Mock());
    private final TrainScheduleService trainService = new TrainScheduleService();

    // 좌측 AI 챗봇 UI
    private final JComboBox<String> cbModel = new JComboBox<>(new String[]{"gemma-4-26b", "qwen-27b"});
    private final JTextArea chatArea = new JTextArea();
    private final JTextField inputField = new JTextField();
    private final JButton btnSend = new JButton("AI 질문하기");

    // 우측 즐겨찾기 UI
    private final JComboBox<String> favTimeBox = new JComboBox<>();
    private final JComboBox<Direction> favDirBox = new JComboBox<>(Direction.values());
    private final JComboBox<Level> favLevelBox = new JComboBox<>(new Level[]{Level.NORMAL, Level.FULL});
    private final DefaultListModel<String> favListModel = new DefaultListModel<>();
    private final List<FavoriteSlot> favorites = new ArrayList<>();
    private final Set<String> alertedTodayKeys = new HashSet<>();

    private record FavoriteSlot(LocalTime time, Direction dir, Level triggerLevel) {
        @Override
        public String toString() {
            return String.format("★ %s 출발 (%s) — [%s] 이상 시 알림",
                    time.format(HM), dir.label, triggerLevel.label);
        }
    }

    public RealtimePanel(SimulationClock clock, Predictor predictor, AlertManager alerts,
                         DefaultListModel<String> logModel, Runnable onTestAlert) {
        this.clock = clock;
        this.predictor = predictor;
        this.alerts = alerts;
        this.logModel = logModel;
        this.onTestAlert = onTestAlert;

        setLayout(new BorderLayout(10, 10));
        setBackground(BG_LIGHT);
        setBorder(new EmptyBorder(10, 12, 10, 12));

        JSplitPane rightSplit = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                buildFavoriteAlertPane(),
                buildPeakAlertSettingPane()
        );
        rightSplit.setResizeWeight(0.52);
        rightSplit.setDividerLocation(285);
        rightSplit.setBorder(null);

        JSplitPane mainSplit = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                buildChatPane(),
                rightSplit
        );
        mainSplit.setResizeWeight(0.50);
        mainSplit.setDividerLocation(510);
        mainSplit.setBorder(null);
        add(mainSplit, BorderLayout.CENTER);

        reloadFavoriteTimes();
        loadFavorites();
        syncFavoritesToAlertManager();

        // 15초 주기 즐겨찾기 시간대 혼잡도 감시
        Timer favMonitor = new Timer(15_000, e -> checkFavoriteCongestionAlerts());
        favMonitor.start();
    }

    // 현재 등록된 즐겨찾기 출발 시각 집합 반환
    public Set<LocalTime> getFavoriteTimes() {
        return favorites.stream().map(FavoriteSlot::time).collect(Collectors.toSet());
    }

    private void syncFavoritesToAlertManager() {
        if (alerts != null) {
            alerts.setFavoriteTimes(getFavoriteTimes());
            alerts.ignorePastTimes(clock.now());
        }
    }

    private JComponent buildChatPane() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBackground(Color.WHITE);
        root.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(10, 12, 10, 12)
        ));

        JPanel top = new JPanel(new BorderLayout(6, 6));
        top.setOpaque(false);

        JPanel titleBar = new JPanel(new BorderLayout());
        titleBar.setOpaque(false);
        JLabel title = new JLabel("AI 셔틀 비서");
        title.setForeground(PRIMARY_TEAL);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));

        JPanel modelBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        modelBox.setOpaque(false);
        modelBox.add(new JLabel("모델:"));
        modelBox.add(cbModel);

        titleBar.add(title, BorderLayout.WEST);
        titleBar.add(modelBox, BorderLayout.EAST);

        JPanel quickBar = new JPanel(new GridLayout(2, 2, 6, 4));
        quickBar.setOpaque(false);
        quickBar.add(createQuickBtn("오늘 날씨 어때?"));
        quickBar.add(createQuickBtn("지금 1호선 지연되는 거 있어?"));
        quickBar.add(createQuickBtn("아침 8시~9시 등교 혼잡도 알려줘"));
        quickBar.add(createQuickBtn("하교 피크 피해서 추천해줘"));

        top.add(titleBar, BorderLayout.NORTH);
        top.add(quickBar, BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH);

        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        chatArea.setFont(new Font("맑은 고딕", Font.PLAIN, 13));
        chatArea.setMargin(new Insets(10, 10, 10, 10));
        chatArea.setText(
                "[AI 셔틀 비서]\n" +
                "실시간 아산시 날씨, 선택 노선별 혼잡도, 1호선 지연 여부, 대체 탑승 시간 추천을 도와드립니다.\n" +
                "예시) \"오늘 날씨 어때?\", \"지금 1호선 지연되는 거 있어?\", \"08:30 등교 버스 탈 만해?\"\n" +
                "------------------------------------------------------------------\n"
        );
        JScrollPane sp = new JScrollPane(chatArea);
        sp.setBorder(BorderFactory.createLineBorder(new Color(0xDCE2E6)));
        root.add(sp, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(6, 0));
        bottom.setOpaque(false);
        inputField.setFont(new Font("맑은 고딕", Font.PLAIN, 13));
        styleBtn(btnSend, ACCENT_RED);

        inputField.addActionListener(e -> sendUserQuestion(inputField.getText()));
        btnSend.addActionListener(e -> sendUserQuestion(inputField.getText()));

        bottom.add(inputField, BorderLayout.CENTER);
        bottom.add(btnSend, BorderLayout.EAST);
        root.add(bottom, BorderLayout.SOUTH);

        return root;
    }

    private JButton createQuickBtn(String text) {
        JButton b = new JButton(text);
        b.setFont(new Font("맑은 고딕", Font.PLAIN, 11));
        b.setBackground(new Color(0xEEF5F6));
        b.setForeground(PRIMARY_TEAL_DARK);
        b.setFocusPainted(false);
        b.addActionListener(e -> sendUserQuestion(text));
        return b;
    }

    private void sendUserQuestion(String rawText) {
        String question = (rawText == null) ? "" : rawText.trim();
        if (question.isEmpty()) return;

        inputField.setText("");
        btnSend.setEnabled(false);
        appendChat("\n[나] " + question + "\n[AI 분석 중...] ");

        String selectedModel = (String) cbModel.getSelectedItem();

        new Thread(() -> {
            String context = buildLiveSystemContext();
            String answer;
            try {
                answer = llmClient.chat(selectedModel, context, question, 512);
            } catch (Exception ex) {
                answer = buildOfflineSmartReply(question, ex.getMessage());
            }

            final String finalReply = answer;
            SwingUtilities.invokeLater(() -> {
                replaceLastLine("[AI (" + selectedModel + ")]\n" + finalReply + "\n");
                btnSend.setEnabled(true);
                inputField.requestFocusInWindow();
            });
        }, "shuttle-llm-chat").start();
    }

    private String buildLiveSystemContext() {
        LocalDateTime now = clock.now();
        LocalDate today = now.toLocalDate();
        LocalTime nowTime = now.toLocalTime();

        String weatherSummary;
        try {
            KmaWeatherService.Forecast f = kmaWeather.forecast(ASAN_REGION, today, nowTime);
            weatherSummary = String.format("충남 아산시 현재 날씨: %s, 기온 %.1f℃", f.weather.label, f.tempC);
        } catch (Exception e) {
            weatherSummary = "충남 아산시 현재 날씨: " + new WeatherService.Mock().at(today, nowTime).label;
        }

        AcademicCalendar.Period period = AcademicCalendar.periodOf(today);
        StringBuilder sb = new StringBuilder();
        sb.append("당신은 셔틀버스 AI 안내 비서입니다. 아래 데이터를 근거로 간결하게 한국어로 답변하세요.\n");
        sb.append("- 현재 시각: ").append(now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))).append("\n");
        sb.append("- ").append(weatherSummary).append("\n");
        sb.append("- 학사일정: ").append(period.label()).append("\n");
        sb.append("- 현재 적용 노선: ").append(Timetable.getActiveRouteName()).append(" (정원 ").append(Timetable.CAPACITY).append("명)\n");

        if (Timetable.runs(today)) {
            sb.append("\n[오늘 시간대별 예측 혼잡도]\n");
            for (Direction d : Direction.values()) {
                sb.append("* 방향: ").append(d.label).append("\n");
                for (LocalTime dep : Timetable.departures(today)) {
                    predictor.predict(today, dep, d).ifPresent(p ->
                            sb.append(String.format("  - %s 출발: 예상 %d명/%d명 (혼잡률 %d%%, %s)\n",
                                    dep.format(HM), Math.round(p.demand()), Timetable.CAPACITY,
                                    Math.round(p.ratio() * 100), p.level().label)));
                }
            }
        }

        // 실시간 1호선 지연 정보 연동
        sb.append("\n[실시간 1호선 전철 운행 및 지연 현황]\n");
        boolean anyDelay = false;
        for (String st : new String[]{"아산역", "천안역"}) {
            List<TrainScheduleService.TrainDeparture> live =
                    trainService.getUpcomingTrains(st, today, nowTime);
            for (TrainScheduleService.TrainDeparture t : live) {
                if (t.isDelayed()) {
                    anyDelay = true;
                    sb.append(String.format("- [지연] %s %s %s행(%s): %s 예정 (+%d분 지연, %s)\n",
                            st, t.trainType(), t.destination(), t.direction(),
                            t.depTime().format(HM), t.delayMinutes(), t.statusMsg()));
                }
            }
        }
        if (!anyDelay) {
            sb.append("- 현재 아산역·천안역 1호선 전철은 모두 정시 운행 중입니다.\n");
        }

        return sb.toString();
    }

    private String buildOfflineSmartReply(String question, String errorMsg) {
        LocalDate today = clock.now().toLocalDate();
        LocalTime now = clock.now().toLocalTime();
        String wxText;
        try {
            KmaWeatherService.Forecast f = kmaWeather.forecast(ASAN_REGION, today, now);
            wxText = String.format("현재 아산시 날씨는 '%s' (%.1f℃)입니다.", f.weather.label, f.tempC);
        } catch (Exception e) {
            wxText = "현재 아산시 날씨는 '" + new WeatherService.Mock().at(today, now).label + "'입니다.";
        }

        if (question.contains("날씨")) {
            return wxText;
        }
        if (question.contains("1호선") || question.contains("지연") || question.contains("전철")) {
            StringBuilder delaySb = new StringBuilder("[실시간 1호선 지연 조회 결과]\n");
            boolean found = false;
            for (String st : new String[]{"아산역", "천안역"}) {
                for (TrainScheduleService.TrainDeparture t : trainService.getUpcomingTrains(st, today, now)) {
                    if (t.isDelayed()) {
                        found = true;
                        delaySb.append(String.format("• %s %s %s행(%s): %s 예정 (+%d분 지연)\n",
                                st, t.trainType(), t.destination(), t.direction(),
                                t.depTime().format(HM), t.delayMinutes()));
                    }
                }
            }
            return found ? delaySb.toString().trim() : "현재 아산역·천안역 1호선 열차는 지연 없이 정시 운행 중입니다.";
        }

        return wxText + "\n현재 적용 노선 [" + Timetable.getActiveRouteName() + "] 기준으로 시간대별 예측 데이터가 준비되어 있습니다.\n"
                + "(안내: AI 서버 호출 사유 - " + errorMsg + ")";
    }

    private JComponent buildFavoriteAlertPane() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBackground(Color.WHITE);
        p.setBorder(new CompoundBorder(
                BorderFactory.createTitledBorder(
                        BorderFactory.createLineBorder(PRIMARY_TEAL, 1),
                        "1. 희망 시간대 즐겨찾기 · 혼잡 급등 자동 알림",
                        TitledBorder.LEFT, TitledBorder.TOP,
                        getFont().deriveFont(Font.BOLD, 13f), PRIMARY_TEAL
                ),
                new EmptyBorder(6, 8, 6, 8)
        ));

        JPanel topControlWrapper = new JPanel(new GridLayout(2, 1, 0, 5));
        topControlWrapper.setOpaque(false);

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row1.setOpaque(false);
        favTimeBox.setPreferredSize(new Dimension(78, 26));
        favDirBox.setPreferredSize(new Dimension(85, 26));
        favLevelBox.setPreferredSize(new Dimension(78, 26));

        row1.add(new JLabel("출발:"));
        row1.add(favTimeBox);
        row1.add(favDirBox);
        row1.add(favLevelBox);
        row1.add(new JLabel("이상 시 알림"));

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row2.setOpaque(false);

        JButton btnAddFav = new JButton("+ 즐겨찾기 추가");
        styleBtn(btnAddFav, PRIMARY_TEAL);
        btnAddFav.setPreferredSize(new Dimension(118, 26));

        JButton btnCheckNow = new JButton("즉시 점검");
        styleBtn(btnCheckNow, ACCENT_RED);
        btnCheckNow.setPreferredSize(new Dimension(88, 26));

        JButton btnRemoveFav = new JButton("선택 삭제");
        styleBtn(btnRemoveFav, new Color(0x64748B));
        btnRemoveFav.setPreferredSize(new Dimension(88, 26));

        row2.add(btnAddFav);
        row2.add(btnCheckNow);
        row2.add(btnRemoveFav);

        topControlWrapper.add(row1);
        topControlWrapper.add(row2);

        JList<String> favList = new JList<>(favListModel);
        favList.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        favList.setFixedCellHeight(26);
        favList.setSelectionBackground(new Color(0xE0F2F1));
        favList.setSelectionForeground(PRIMARY_TEAL_DARK);

        JScrollPane sp = new JScrollPane(favList);
        sp.setBorder(BorderFactory.createLineBorder(new Color(0xCBD5E1)));

        JLabel guideLabel = new JLabel("<html>※ 현재 시각 이전의 지난 즐겨찾기 시간은 프로그램 시작 시 자동으로 제외됩니다.</html>");
        guideLabel.setForeground(new Color(0x475569));
        guideLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 11));

        btnAddFav.addActionListener(e -> addFavoriteSlot());
        btnCheckNow.addActionListener(e -> {
            if (favorites.isEmpty()) {
                JOptionPane.showMessageDialog(this, "먼저 즐겨찾기 시간대를 추가해 주세요.");
                return;
            }
            alertedTodayKeys.clear();
            checkFavoriteCongestionAlerts(true);
            JOptionPane.showMessageDialog(this, "등록된 즐겨찾기 시간대의 혼잡도를 점검했습니다.");
        });
        btnRemoveFav.addActionListener(e -> {
            int idx = favList.getSelectedIndex();
            if (idx >= 0) {
                favorites.remove(idx);
                favListModel.remove(idx);
                saveFavorites();
                syncFavoritesToAlertManager();
            } else {
                JOptionPane.showMessageDialog(this, "목록에서 삭제할 항목을 먼저 선택해 주세요.");
            }
        });

        p.add(topControlWrapper, BorderLayout.NORTH);
        p.add(sp, BorderLayout.CENTER);
        p.add(guideLabel, BorderLayout.SOUTH);
        return p;
    }

    private JComponent buildPeakAlertSettingPane() {
        JPanel p = new JPanel(new BorderLayout(6, 6));
        p.setBackground(Color.WHITE);
        p.setBorder(new CompoundBorder(
                BorderFactory.createTitledBorder(
                        BorderFactory.createLineBorder(PRIMARY_TEAL, 1),
                        "2. 혼잡 피크타임 사전 알림 설정 · 통합 알림 기록",
                        TitledBorder.LEFT, TitledBorder.TOP,
                        getFont().deriveFont(Font.BOLD, 13f), PRIMARY_TEAL
                ),
                new EmptyBorder(6, 8, 6, 8)
        ));

        JPanel controlBox = new JPanel(new GridLayout(2, 1, 0, 5));
        controlBox.setOpaque(false);

        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row1.setOpaque(false);

        JToggleButton btnToggleAlert = new JToggleButton("알림 ON", true);
        btnToggleAlert.setPreferredSize(new Dimension(88, 26));
        btnToggleAlert.setBackground(PRIMARY_TEAL);
        btnToggleAlert.setForeground(Color.WHITE);
        btnToggleAlert.setFocusPainted(false);
        btnToggleAlert.setBorderPainted(false);
        btnToggleAlert.setOpaque(true);
        btnToggleAlert.setFont(btnToggleAlert.getFont().deriveFont(Font.BOLD, 12f));

        JComboBox<String> leadBox = new JComboBox<>(new String[]{"10분 전", "15분 전", "20분 전", "30분 전"});
        leadBox.setPreferredSize(new Dimension(92, 26));
        leadBox.setSelectedItem("10분 전");
        if (alerts != null) alerts.setLeadMinutes(10);

        JButton btnTest = new JButton("테스트 알림");
        styleBtn(btnTest, ACCENT_RED);
        btnTest.setPreferredSize(new Dimension(96, 26));

        row1.add(btnToggleAlert);
        row1.add(new JLabel("출발:"));
        row1.add(leadBox);
        row1.add(btnTest);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        row2.setOpaque(false);
        JLabel lblOnlyFull = new JLabel("[혼잡] 단계 발생 시에만 사전 알림 전송");
        lblOnlyFull.setOpaque(true);
        lblOnlyFull.setBackground(new Color(0xFDECEF));
        lblOnlyFull.setForeground(ACCENT_RED);
        lblOnlyFull.setBorder(new CompoundBorder(
                BorderFactory.createLineBorder(ACCENT_RED),
                new EmptyBorder(2, 8, 2, 8)
        ));
        lblOnlyFull.setFont(lblOnlyFull.getFont().deriveFont(Font.BOLD, 11f));
        row2.add(lblOnlyFull);

        controlBox.add(row1);
        controlBox.add(row2);

        btnToggleAlert.addActionListener(e -> {
            boolean enabled = btnToggleAlert.isSelected();
            if (alerts != null) alerts.setEnabled(enabled);
            if (enabled) {
                btnToggleAlert.setText("알림 ON");
                btnToggleAlert.setBackground(PRIMARY_TEAL);
            } else {
                btnToggleAlert.setText("알림 OFF");
                btnToggleAlert.setBackground(new Color(0x64748B));
            }
        });

        leadBox.addActionListener(e -> {
            String sel = (String) leadBox.getSelectedItem();
            if (sel != null && alerts != null) {
                int mins = Integer.parseInt(sel.replaceAll("[^0-9]", ""));
                alerts.setLeadMinutes(mins);
                alerts.resetSent();
                alerts.ignorePastTimes(clock.now());
            }
        });

        btnTest.addActionListener(e -> {
            if (onTestAlert != null) onTestAlert.run();
        });

        JList<String> logList = new JList<>(logModel);
        logList.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        JScrollPane spLog = new JScrollPane(logList);
        spLog.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(0xCBD5E1)),
                "최근 알림 발송 기록",
                TitledBorder.LEFT, TitledBorder.TOP,
                getFont().deriveFont(Font.PLAIN, 11f), Color.DARK_GRAY
        ));

        p.add(controlBox, BorderLayout.NORTH);
        p.add(spLog, BorderLayout.CENTER);
        return p;
    }

    public void reloadFavoriteTimes() {
        favTimeBox.removeAllItems();
        for (LocalTime t : Timetable.departures()) {
            favTimeBox.addItem(t.format(HM));
        }
    }

    private void addFavoriteSlot() {
        Object sel = favTimeBox.getSelectedItem();
        if (sel == null) return;
        LocalTime t = LocalTime.parse(sel.toString());
        Direction d = (Direction) favDirBox.getSelectedItem();
        Level lv = (Level) favLevelBox.getSelectedItem();

        for (int i = 0; i < favorites.size(); i++) {
            FavoriteSlot existing = favorites.get(i);
            if (existing.time.equals(t) && existing.dir == d) {
                FavoriteSlot updated = new FavoriteSlot(t, d, lv);
                favorites.set(i, updated);
                favListModel.set(i, updated.toString());
                saveFavorites();
                syncFavoritesToAlertManager();
                return;
            }
        }

        FavoriteSlot slot = new FavoriteSlot(t, d, lv);
        favorites.add(slot);
        favListModel.addElement(slot.toString());
        saveFavorites();
        syncFavoritesToAlertManager();
    }

    private void saveFavorites() {
        try {
            if (FAVORITES_FILE.getParent() != null) {
                Files.createDirectories(FAVORITES_FILE.getParent());
            }
            try (BufferedWriter bw = Files.newBufferedWriter(FAVORITES_FILE, StandardCharsets.UTF_8)) {
                bw.write("time,dir,level");
                bw.newLine();
                for (FavoriteSlot f : favorites) {
                    bw.write(f.time.format(HM) + "," + f.dir.name() + "," + f.triggerLevel.name());
                    bw.newLine();
                }
            }
        } catch (IOException e) {
            System.err.println("[즐겨찾기 저장 오류] " + e.getMessage());
        }
    }

    private void loadFavorites() {
        favorites.clear();
        favListModel.clear();
        if (!Files.exists(FAVORITES_FILE)) return;

        try (BufferedReader br = Files.newBufferedReader(FAVORITES_FILE, StandardCharsets.UTF_8)) {
            String line;
            boolean header = true;
            while ((line = br.readLine()) != null) {
                if (header) { header = false; continue; }
                if (line.isBlank()) continue;
                String[] parts = line.split(",");
                if (parts.length < 3) continue;
                LocalTime t = LocalTime.parse(parts[0].trim());
                Direction d = Direction.valueOf(parts[1].trim());
                Level lv = Level.valueOf(parts[2].trim());

                FavoriteSlot slot = new FavoriteSlot(t, d, lv);
                favorites.add(slot);
                favListModel.addElement(slot.toString());
            }
        } catch (Exception e) {
            System.err.println("[즐겨찾기 불러오기 오류] " + e.getMessage());
        }
    }

    private void checkFavoriteCongestionAlerts() {
        checkFavoriteCongestionAlerts(false);
    }

    // 현재 시각 이후(미래) 즐겨찾기 시간대만 검사하여 중복 없이 알림 발송
    private void checkFavoriteCongestionAlerts(boolean manualCheck) {
        LocalDateTime now = clock.now();
        LocalDate today = now.toLocalDate();
        LocalTime nowTime = now.toLocalTime();
        if (!Timetable.runs(today) || favorites.isEmpty()) return;

        for (FavoriteSlot fav : favorites) {
            // 수동 점검이 아니면 이미 지나간 시간대(예: 11시 시작 시 08시)는 알림 차단
            if (!manualCheck && !fav.time.isAfter(nowTime)) {
                continue;
            }

            Optional<Predictor.Prediction> po = predictor.predict(today, fav.time, fav.dir);
            if (po.isEmpty()) continue;
            Predictor.Prediction pred = po.get();

            if (pred.level().atLeast(fav.triggerLevel)) {
                String key = today + "|" + fav.time + "|" + fav.dir;
                if (alertedTodayKeys.contains(key)) continue;
                alertedTodayKeys.add(key);

                String msg = String.format("즐겨찾기 %s (%s) 셔틀 예상 혼잡도 %d%%(%s)입니다. 여유 있게 이동하세요.",
                        fav.time.format(HM), fav.dir.label, Math.round(pred.ratio() * 100), pred.level().label);

                logModel.add(0, "[" + nowTime.format(HM) + "] 즐겨찾기 알림 — " + msg);
                Toast.show(SwingUtilities.getWindowAncestor(this),
                        "즐겨찾기 셔틀 혼잡 알림", msg, pred.level().color);
            }
        }
    }

    private void appendChat(String text) {
        chatArea.append(text);
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    private void replaceLastLine(String replacement) {
        String current = chatArea.getText();
        int idx = current.lastIndexOf("[AI 분석 중...]");
        if (idx >= 0) {
            chatArea.setText(current.substring(0, idx) + replacement);
        } else {
            chatArea.append(replacement);
        }
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    private static void styleBtn(JButton btn, Color bg) {
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setOpaque(true);
        btn.setFont(btn.getFont().deriveFont(Font.BOLD, 12f));
    }
}