package shuttle;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;

// 셔틀버스 혼잡도 분석 및 예측 시스템 메인 패널
public class MainPanel extends JPanel {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd (E) HH:mm:ss", Locale.KOREAN);

    // GUI 포인트 컬러 (청록색 & 레드)
    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color PRIMARY_TEAL_DARK = new Color(0x00525E);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Color BG_LIGHT = new Color(0xF6F8FA);
    private static final Color UNION_YELLOW_BG = new Color(0xFEF9C3);
    private static final Color UNION_YELLOW_SEL = new Color(0xFDE047);
    private static final Color UNION_BROWN_FG = new Color(0x854D0E);

    private final SimulationClock clock;
    private final HistoryRepository history;
    private final WeatherService weather;
    private final Predictor predictor;
    private final AlertManager alerts;
    private final TrainScheduleService trainService = new TrainScheduleService();
    private final DefaultListModel<String> alertLogModel = new DefaultListModel<>();

    // 상단 컨트롤 바 컴포넌트
    private final JComboBox<Direction> dirCombo = new JComboBox<>(Direction.values());
    private final JSpinner simYearSpinner;
    private final JSpinner simMonthSpinner;
    private final JSpinner simDaySpinner;
    private final JSpinner simTimeSpinner;
    private final JComboBox<String> speedCombo = new JComboBox<>(new String[]{"실시간 (1x)", "빠르게 (10x)", "초고속 (120x)", "초고속 (300x)", "일시정지"});
    private final JLabel weatherBadge = new JLabel();
    private final JLabel periodBadge = new JLabel();
    private final JLabel clockLabel = new JLabel();
    private final JLabel activeRouteHeaderBadge = new JLabel();

    // 탭 & 하위 패널
    private final JTabbedPane tabs = new JTabbedPane();
    private final RouteTimetablePanel routePanel;
    private final HistoryDataPanel historyDataPanel;
    private final RealtimePanel assistantPanel;

    // 실시간 혼잡도 탭 컴포넌트
    private final JLabel liveHeroTitleLabel = new JLabel("다음 셔틀 --:-- · --분 후 출발");
    private final JLabel liveCountdownLabel = new JLabel("--분 --초 후 출발");
    private final JLabel liveHeroSubLabel = new JLabel("예상 수요: - 명 / 정원 40명");
    private final JLabel liveHeroTipLabel = new JLabel("운행 정보를 불러오는 중입니다.");
    private final JLabel liveRouteBadgeLabel = new JLabel("전체 노선 통합 · 등교 (캠퍼스행)");
    private final JLabel liveRoutePathLabel = new JLabel("주요 역·터미널 > 캠퍼스");
    private final TitledBorder liveTableBorder;
    private final DefaultTableModel liveScheduleModel;

    // 실시간 혼잡도 탭 우측 가장자리 사이드바 컴포넌트
    private final List<JToggleButton> edgeRouteButtons = new ArrayList<>();
    private final JPanel trainStationBtnBar = new JPanel(new GridLayout(1, 4, 4, 0));
    private final JPanel trainDirFilterBar = new JPanel(new GridLayout(1, 4, 4, 0));
    private final JLabel trainDelaySummaryBanner = new JLabel("1호선 · KTX 실시간 지연 확인 중...");
    private final JPanel trainListBox = new JPanel();
    private String selectedTrainStation = "아산역";
    private String trainDirMode = "AUTO";

    // 시간대별 예측 탭 컴포넌트
    private final JSpinner chartMonthSpinner;
    private final JSpinner chartDaySpinner;
    private final JToggleButton fullRangeBtn = new JToggleButton("전체 시간표 (08~22시)", true);
    private final ChartPanel chart = new ChartPanel();
    private final JLabel chartSummary = new JLabel(" ");

    // 하단 상태바 알림 미리보기 라벨
    private final JLabel bottomAlertLabel = new JLabel(" ");

    private final javax.swing.Timer uiTimer;

    public MainPanel() {
        this.clock = new SimulationClock();
        Region defaultRegion = new Region("충청남도 아산시", 60, 110);
        this.weather = new KmaWeatherService(defaultRegion, new WeatherService.Mock());
        this.history = new HistoryRepository(Path.of("data", "shuttle_history.csv"), this.weather);
        this.history.loadOrGenerate();
        this.predictor = new Predictor(this.history, this.weather);

        setLayout(new BorderLayout(0, 0));
        setBackground(BG_LIGHT);

        LocalDateTime initNow = clock.now();
        int initMaxDay = YearMonth.of(initNow.getYear(), initNow.getMonthValue()).lengthOfMonth();

        simYearSpinner = new JSpinner(new SpinnerNumberModel(initNow.getYear(), 2024, 2030, 1));
        simYearSpinner.setEditor(new JSpinner.NumberEditor(simYearSpinner, "#"));
        simMonthSpinner = new JSpinner(new SpinnerNumberModel(initNow.getMonthValue(), 1, 12, 1));
        simDaySpinner = new JSpinner(new SpinnerNumberModel(initNow.getDayOfMonth(), 1, initMaxDay, 1));

        Date initDate = Date.from(initNow.atZone(ZoneId.systemDefault()).toInstant());
        simTimeSpinner = new JSpinner(new SpinnerDateModel(initDate, null, null, Calendar.MINUTE));
        simTimeSpinner.setEditor(new JSpinner.DateEditor(simTimeSpinner, "HH:mm"));

        chartMonthSpinner = new JSpinner(new SpinnerNumberModel(initNow.getMonthValue(), 1, 12, 1));
        chartDaySpinner = new JSpinner(new SpinnerNumberModel(initNow.getDayOfMonth(), 1, initMaxDay, 1));

        simMonthSpinner.addChangeListener(e -> resetDayToFirst(simYearSpinner, simMonthSpinner, simDaySpinner));
        simYearSpinner.addChangeListener(e -> updateDayMaxBound(simYearSpinner, simMonthSpinner, simDaySpinner));
        chartMonthSpinner.addChangeListener(e -> {
            resetDayToFirst(simYearSpinner, chartMonthSpinner, chartDaySpinner);
            refreshChart();
        });

        this.alerts = new AlertManager(
                predictor,
                (now, dep, dir) -> predictor.predict(now.toLocalDate(), dep, dir),
                (title, message, level) -> SwingUtilities.invokeLater(() -> {
                    String ts = clock.now().format(HM);
                    String logText = "[" + ts + "] " + title + " — " + message;
                    alertLogModel.add(0, logText);
                    bottomAlertLabel.setText("알림: " + title);
                    Toast.show(SwingUtilities.getWindowAncestor(this), title, message, level.color);
                })
        );

        liveScheduleModel = new DefaultTableModel(
                new String[]{"출발", "노선 · 방향", "남은 시간", "예상 수요", "혼잡률", "혼잡도", "비고"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        liveTableBorder = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(PRIMARY_TEAL, 1),
                "이후 출발편 예상 혼잡도",
                TitledBorder.LEFT, TitledBorder.TOP,
                new Font("맑은 고딕", Font.BOLD, 12), PRIMARY_TEAL
        );

        this.routePanel = new RouteTimetablePanel(this::dir, this::refreshAll);
        this.historyDataPanel = new HistoryDataPanel(this.history, this.predictor, this::refreshAll);
        this.assistantPanel = new RealtimePanel(
                clock, predictor, alerts, alertLogModel,
                () -> alerts.sendTestAlert(clock.now(), dir())
        );

        add(buildHeaderArea(), BorderLayout.NORTH);

        tabs.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        tabs.addTab("노선별 시간표 (DB)", routePanel);
        tabs.addTab("실시간 혼잡도", buildLiveStatusTab());
        tabs.addTab("시간대별 예측", buildChartTab());
        tabs.addTab("AI 셔틀 비서 · 알림", assistantPanel);
        tabs.addTab("이력 데이터 (CSV · 누적 기록)", historyDataPanel);
        tabs.addTab("4대 예매 바로가기 · 통학/고속버스", new BookingAndShuttlePanel());
        tabs.setSelectedIndex(1);

        add(tabs, BorderLayout.CENTER);

        JPanel footerBar = new JPanel(new BorderLayout());
        footerBar.setBackground(Color.WHITE);
        footerBar.setBorder(new CompoundBorder(
                new MatteBorder(1, 0, 0, 0, new Color(215, 222, 230)),
                new EmptyBorder(4, 12, 5, 12)
        ));
        bottomAlertLabel.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        bottomAlertLabel.setForeground(PRIMARY_TEAL);

        JLabel footerRight = new JLabel("CAMPUS SHUTTLE ANALYTICS SYSTEM");
        footerRight.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        footerRight.setForeground(Color.GRAY);

        footerBar.add(bottomAlertLabel, BorderLayout.WEST);
        footerBar.add(footerRight, BorderLayout.EAST);
        add(footerBar, BorderLayout.SOUTH);

        alerts.setFavoriteTimes(assistantPanel.getFavoriteTimes());
        alerts.ignorePastTimes(clock.now());

        dirCombo.addActionListener(e -> {
            routePanel.refreshDirectionDisplay();
            refreshAll();
        });
        speedCombo.addActionListener(e -> applySpeed());

        refreshAll();

        uiTimer = new javax.swing.Timer(250, e -> tick());
        uiTimer.start();
    }

    private static void resetDayToFirst(JSpinner yearSp, JSpinner monthSp, JSpinner daySp) {
        int y = (Integer) yearSp.getValue();
        int m = (Integer) monthSp.getValue();
        int maxDay = YearMonth.of(y, m).lengthOfMonth();
        SpinnerNumberModel model = (SpinnerNumberModel) daySp.getModel();
        model.setMaximum(maxDay);
        model.setValue(1);
    }

    private static void updateDayMaxBound(JSpinner yearSp, JSpinner monthSp, JSpinner daySp) {
        int y = (Integer) yearSp.getValue();
        int m = (Integer) monthSp.getValue();
        int maxDay = YearMonth.of(y, m).lengthOfMonth();
        SpinnerNumberModel model = (SpinnerNumberModel) daySp.getModel();
        model.setMaximum(maxDay);
        if ((Integer) model.getValue() > maxDay) {
            model.setValue(maxDay);
        }
    }

    private JPanel buildHeaderArea() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(Color.WHITE);

        JPanel banner = new JPanel(new BorderLayout());
        banner.setBackground(Color.WHITE);
        banner.setBorder(new EmptyBorder(10, 16, 8, 16));

        JPanel leftBrandBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        leftBrandBox.setOpaque(false);
        leftBrandBox.add(new JLabel(new BusIcon(46, 46, true)));

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 0, 2));
        titleBox.setOpaque(false);

        JLabel subTitle = new JLabel("CAMPUS SHUTTLE ANALYTICS SYSTEM · 아산캠퍼스");
        subTitle.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        subTitle.setForeground(ACCENT_RED);

        JPanel mainTitleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        mainTitleRow.setOpaque(false);
        JLabel mainTitle = new JLabel("셔틀버스 혼잡도 프로그램");
        mainTitle.setFont(new Font("맑은 고딕", Font.BOLD, 20));
        mainTitle.setForeground(new Color(20, 30, 45));

        activeRouteHeaderBadge.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        activeRouteHeaderBadge.setForeground(ACCENT_RED);

        mainTitleRow.add(mainTitle);
        mainTitleRow.add(activeRouteHeaderBadge);

        titleBox.add(subTitle);
        titleBox.add(mainTitleRow);
        leftBrandBox.add(titleBox);

        JPanel statusBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 10));
        statusBox.setOpaque(false);

        weatherBadge.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        periodBadge.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        periodBadge.setForeground(PRIMARY_TEAL);

        clockLabel.setFont(new Font("맑은 고딕", Font.BOLD, 14));
        clockLabel.setForeground(ACCENT_RED);

        statusBox.add(weatherBadge);
        statusBox.add(new JLabel("|"));
        statusBox.add(periodBadge);
        statusBox.add(new JLabel("|"));
        statusBox.add(clockLabel);

        banner.add(leftBrandBox, BorderLayout.WEST);
        banner.add(statusBox, BorderLayout.EAST);

        JPanel controlBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        controlBar.setBackground(PRIMARY_TEAL);

        controlBar.add(createWhiteLabel("방향"));
        dirCombo.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        controlBar.add(dirCombo);

        controlBar.add(Box.createHorizontalStrut(8));
        controlBar.add(createWhiteLabel("시연 시각"));
        controlBar.add(simYearSpinner);
        controlBar.add(createWhiteLabel("년"));
        controlBar.add(simMonthSpinner);
        controlBar.add(createWhiteLabel("월"));
        controlBar.add(simDaySpinner);
        controlBar.add(createWhiteLabel("일"));
        controlBar.add(simTimeSpinner);
        controlBar.add(speedCombo);

        JButton applyBtn = new JButton("적용");
        applyBtn.setBackground(ACCENT_RED);
        applyBtn.setForeground(Color.WHITE);
        applyBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        applyBtn.setFocusPainted(false);
        applyBtn.addActionListener(e -> applySimulatedDateTime());

        JButton nowBtn = new JButton("현재 시각");
        nowBtn.setBackground(PRIMARY_TEAL_DARK);
        nowBtn.setForeground(Color.WHITE);
        nowBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        nowBtn.setFocusPainted(false);
        nowBtn.addActionListener(e -> resetToRealNow());

        controlBar.add(applyBtn);
        controlBar.add(nowBtn);

        wrapper.add(banner, BorderLayout.NORTH);
        wrapper.add(controlBar, BorderLayout.SOUTH);
        return wrapper;
    }

    private static JLabel createWhiteLabel(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(Color.WHITE);
        l.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        return l;
    }

    // 실시간 혼잡도 탭
    private JPanel buildLiveStatusTab() {
        JPanel panel = new JPanel(new BorderLayout(10, 10));
        panel.setBackground(BG_LIGHT);
        panel.setBorder(new EmptyBorder(10, 14, 10, 14));

        JPanel heroCard = new JPanel(new BorderLayout(16, 6));
        heroCard.setBackground(Color.WHITE);
        heroCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, ACCENT_RED),
                new EmptyBorder(12, 16, 12, 16)
        ));

        JPanel leftInfo = new JPanel(new GridLayout(3, 1, 0, 4));
        leftInfo.setOpaque(false);

        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        topRow.setOpaque(false);
        liveHeroTitleLabel.setFont(new Font("맑은 고딕", Font.BOLD, 19));
        liveHeroTitleLabel.setForeground(new Color(20, 30, 45));

        liveCountdownLabel.setFont(new Font("맑은 고딕", Font.BOLD, 14));
        liveCountdownLabel.setForeground(PRIMARY_TEAL);

        topRow.add(liveHeroTitleLabel);
        topRow.add(liveCountdownLabel);

        liveHeroSubLabel.setFont(new Font("맑은 고딕", Font.BOLD, 14));
        liveHeroSubLabel.setForeground(ACCENT_RED);

        liveHeroTipLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        liveHeroTipLabel.setForeground(new Color(51, 65, 85));

        leftInfo.add(topRow);
        leftInfo.add(liveHeroSubLabel);
        leftInfo.add(liveHeroTipLabel);

        JPanel rightRouteBox = new JPanel(new GridLayout(2, 1, 0, 6));
        rightRouteBox.setBackground(new Color(0xF8FAFC));
        rightRouteBox.setBorder(new CompoundBorder(
                BorderFactory.createLineBorder(PRIMARY_TEAL, 1),
                new EmptyBorder(10, 18, 10, 18)
        ));

        JPanel routeTitleLine = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
        routeTitleLine.setOpaque(false);
        routeTitleLine.add(new JLabel(new BusIcon(20, 20, false)));
        liveRouteBadgeLabel.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        liveRouteBadgeLabel.setForeground(PRIMARY_TEAL);
        routeTitleLine.add(liveRouteBadgeLabel);

        liveRoutePathLabel.setHorizontalAlignment(SwingConstants.CENTER);
        liveRoutePathLabel.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        liveRoutePathLabel.setForeground(new Color(30, 41, 59));

        rightRouteBox.add(routeTitleLine);
        rightRouteBox.add(liveRoutePathLabel);

        heroCard.add(leftInfo, BorderLayout.CENTER);
        heroCard.add(rightRouteBox, BorderLayout.EAST);
        panel.add(heroCard, BorderLayout.NORTH);

        JTable table = new JTable(liveScheduleModel);
        table.setRowHeight(30);
        table.getTableHeader().setBackground(new Color(0xE2E8F0));
        table.getTableHeader().setForeground(new Color(30, 41, 59));
        table.getTableHeader().setFont(new Font("맑은 고딕", Font.BOLD, 12));
        table.getTableHeader().setReorderingAllowed(false);

        DefaultTableCellRenderer center = new DefaultTableCellRenderer();
        center.setHorizontalAlignment(SwingConstants.CENTER);
        for (int i : new int[]{2, 3, 6}) {
            table.getColumnModel().getColumn(i).setCellRenderer(center);
        }

        table.getColumnModel().getColumn(0).setCellRenderer(new StudentUnionTimeRenderer());

        table.getColumnModel().getColumn(0).setPreferredWidth(68);
        table.getColumnModel().getColumn(1).setPreferredWidth(185);
        table.getColumnModel().getColumn(2).setPreferredWidth(75);
        table.getColumnModel().getColumn(3).setPreferredWidth(95);
        table.getColumnModel().getColumn(4).setPreferredWidth(180);
        table.getColumnModel().getColumn(5).setPreferredWidth(78);
        table.getColumnModel().getColumn(6).setPreferredWidth(58);

        table.getColumnModel().getColumn(4).setCellRenderer(new CongestionBarRenderer());
        table.getColumnModel().getColumn(5).setCellRenderer(new LevelBadgeRenderer());

        JPanel tableWrapper = new JPanel(new BorderLayout(0, 4));
        tableWrapper.setOpaque(false);
        tableWrapper.setBorder(liveTableBorder);

        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createEmptyBorder());
        tableWrapper.add(sp, BorderLayout.CENTER);

        JLabel unionLegend = new JLabel("※ 노란색 음영 및 <시각> 표시(예: <13:40>)는 평일 학생회관 정류장에서 탑승 가능한 시간입니다.");
        unionLegend.setFont(new Font("맑은 고딕", Font.PLAIN, 11));
        unionLegend.setForeground(UNION_BROWN_FG);
        unionLegend.setBorder(new EmptyBorder(2, 6, 3, 6));
        tableWrapper.add(unionLegend, BorderLayout.SOUTH);

        panel.add(tableWrapper, BorderLayout.CENTER);
        panel.add(buildEdgeSidebarPanel(), BorderLayout.EAST);

        return panel;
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

    // 실시간 혼잡도 탭 우측 가장자리 패널
    private JPanel buildEdgeSidebarPanel() {
        JPanel side = new JPanel(new BorderLayout(0, 8));
        side.setPreferredSize(new Dimension(390, 0));
        side.setOpaque(false);

        JPanel trainCard = new JPanel(new BorderLayout(0, 6));
        trainCard.setBackground(Color.WHITE);
        trainCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 6, 0, 0, ACCENT_RED),
                new EmptyBorder(8, 10, 8, 10)
        ));

        JPanel trainHeader = new JPanel(new BorderLayout(0, 5));
        trainHeader.setOpaque(false);

        JLabel tTitle = new JLabel("실시간 전철 · 열차 도착 및 지연 현황");
        tTitle.setFont(new Font("맑은 고딕", Font.BOLD, 13));
        tTitle.setForeground(ACCENT_RED);

        trainDelaySummaryBanner.setOpaque(true);
        trainDelaySummaryBanner.setBackground(new Color(0xF1F5F9));
        trainDelaySummaryBanner.setForeground(new Color(0x334155));
        trainDelaySummaryBanner.setFont(new Font("맑은 고딕", Font.BOLD, 11));
        trainDelaySummaryBanner.setBorder(new CompoundBorder(
                BorderFactory.createLineBorder(new Color(0xCBD5E1)),
                new EmptyBorder(4, 8, 4, 8)
        ));

        trainStationBtnBar.setOpaque(false);
        for (String st : new String[]{"아산역", "천안아산역", "천안역", "온양온천역"}) {
            JButton stBtn = new JButton(st);
            stBtn.setFont(new Font("맑은 고딕", Font.BOLD, 11));
            stBtn.setMargin(new Insets(3, 4, 3, 4));
            stBtn.setFocusPainted(false);
            stBtn.addActionListener(e -> {
                selectedTrainStation = st;
                refreshEdgeSidebar(clock.now());
            });
            trainStationBtnBar.add(stBtn);
        }

        trainDirFilterBar.setOpaque(false);
        String[][] dirButtons = {
                {"AUTO", "등·하교 자동"},
                {"DOWN", "등교(서울→천안)"},
                {"UP", "하교(천안→서울)"},
                {"ALL", "상·하행 전체"}
        };
        for (String[] pair : dirButtons) {
            final String modeKey = pair[0];
            JButton dBtn = new JButton(pair[1]);
            dBtn.setActionCommand(modeKey);
            dBtn.setFont(new Font("맑은 고딕", Font.BOLD, 10));
            dBtn.setMargin(new Insets(3, 2, 3, 2));
            dBtn.setFocusPainted(false);
            dBtn.addActionListener(e -> {
                trainDirMode = modeKey;
                refreshEdgeSidebar(clock.now());
            });
            trainDirFilterBar.add(dBtn);
        }

        JPanel titleAndBanner = new JPanel(new GridLayout(2, 1, 0, 4));
        titleAndBanner.setOpaque(false);
        titleAndBanner.add(tTitle);
        titleAndBanner.add(trainDelaySummaryBanner);

        JPanel filterBars = new JPanel(new GridLayout(2, 1, 0, 4));
        filterBars.setOpaque(false);
        filterBars.add(trainStationBtnBar);
        filterBars.add(trainDirFilterBar);

        trainHeader.add(titleAndBanner, BorderLayout.NORTH);
        trainHeader.add(filterBars, BorderLayout.SOUTH);
        trainCard.add(trainHeader, BorderLayout.NORTH);

        trainListBox.setLayout(new BoxLayout(trainListBox, BoxLayout.Y_AXIS));
        trainListBox.setBackground(Color.WHITE);
        JScrollPane trainScroll = new JScrollPane(trainListBox);
        trainScroll.setBorder(BorderFactory.createLineBorder(new Color(0xCBD5E1)));
        trainScroll.getVerticalScrollBar().setUnitIncrement(14);
        trainCard.add(trainScroll, BorderLayout.CENTER);
        side.add(trainCard, BorderLayout.CENTER);

        JPanel routeCard = new JPanel(new BorderLayout(0, 6));
        routeCard.setBackground(Color.WHITE);
        routeCard.setBorder(new CompoundBorder(
                new MatteBorder(0, 5, 0, 0, PRIMARY_TEAL),
                new EmptyBorder(8, 10, 8, 10)
        ));
        JLabel rTitle = new JLabel("셔틀 노선 빠른 전환 (실시간 필터)");
        rTitle.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        rTitle.setForeground(PRIMARY_TEAL);
        routeCard.add(rTitle, BorderLayout.NORTH);

        JPanel btnGrid = new JPanel(new GridLayout(2, 2, 5, 5));
        btnGrid.setOpaque(false);
        ButtonGroup bg = new ButtonGroup();
        edgeRouteButtons.clear();

        String[] routeNames = {"천안아산역(KTX)", "천안터미널", "천안역", "온양온천역"};
        for (String rName : routeNames) {
            JToggleButton btn = new JToggleButton(rName);
            btn.setFont(new Font("맑은 고딕", Font.BOLD, 11));
            btn.setFocusPainted(false);
            btn.setSelected(Timetable.getActiveRouteName().contains(rName));
            btn.addActionListener(e -> {
                if (routePanel != null) {
                    routePanel.selectRouteByName(rName);
                }
                if (rName.contains("온양")) selectedTrainStation = "온양온천역";
                else if (rName.contains("천안역")) selectedTrainStation = "천안역";
                else if (rName.contains("KTX") || rName.contains("아산")) selectedTrainStation = "천안아산역";
                refreshAll();
            });
            bg.add(btn);
            edgeRouteButtons.add(btn);
            btnGrid.add(btn);
        }
        routeCard.add(btnGrid, BorderLayout.CENTER);

        JLabel contactLbl = new JLabel(
                "<html>• 운행·민원: <b>백우관광 041-544-8710</b> | 관리: <b>학생지원팀 041-530-2152</b></html>"
        );
        contactLbl.setFont(new Font("맑은 고딕", Font.PLAIN, 10));
        contactLbl.setForeground(new Color(51, 65, 85));
        routeCard.add(contactLbl, BorderLayout.SOUTH);

        side.add(routeCard, BorderLayout.SOUTH);

        return side;
    }

    private void refreshEdgeSidebar(LocalDateTime now) {
        String activeRoute = Timetable.getActiveRouteName();

        for (JToggleButton btn : edgeRouteButtons) {
            String bText = btn.getText();
            boolean matched;
            if (bText.contains("온양")) {
                matched = activeRoute.contains("온양");
            } else if (bText.contains("KTX") || bText.contains("아산") || bText.contains("탕정")) {
                matched = !activeRoute.contains("온양") && (activeRoute.contains("KTX") || activeRoute.contains("아산") || activeRoute.contains("탕정"));
            } else if (bText.contains("터미널")) {
                matched = !activeRoute.contains("온양") && activeRoute.contains("터미널");
            } else {
                matched = activeRoute.contains(bText);
            }
            btn.setSelected(matched);
        }

        for (Component c : trainStationBtnBar.getComponents()) {
            if (c instanceof JButton b) {
                boolean active = b.getText().equals(selectedTrainStation);
                b.setBackground(active ? PRIMARY_TEAL : new Color(0xF1F5F9));
                b.setForeground(active ? Color.WHITE : Color.DARK_GRAY);
            }
        }

        for (Component c : trainDirFilterBar.getComponents()) {
            if (c instanceof JButton b) {
                boolean active = b.getActionCommand().equals(trainDirMode);
                b.setBackground(active ? ACCENT_RED : new Color(0xF1F5F9));
                b.setForeground(active ? Color.WHITE : Color.DARK_GRAY);
            }
        }

        String effectiveDirFilter;
        String dirContextLabel;
        if ("AUTO".equals(trainDirMode)) {
            if (dir() == Direction.TO_CAMPUS) {
                effectiveDirFilter = "DOWN";
                dirContextLabel = "등교 연계 · 하행(서울→천안·아산)";
            } else {
                effectiveDirFilter = "UP";
                dirContextLabel = "하교 연계 · 상행(천안·아산→서울)";
            }
        } else if ("DOWN".equals(trainDirMode)) {
            effectiveDirFilter = "DOWN";
            dirContextLabel = "하행(서울→천안·아산 방면)";
        } else if ("UP".equals(trainDirMode)) {
            effectiveDirFilter = "UP";
            dirContextLabel = "상행(천안·아산→서울 방면)";
        } else {
            effectiveDirFilter = "ALL";
            dirContextLabel = "상·하행 전체";
        }

        trainListBox.removeAll();
        List<TrainScheduleService.TrainDeparture> trains =
                trainService.getUpcomingTrains(selectedTrainStation, now.toLocalDate(), now.toLocalTime(), effectiveDirFilter);

        long delayedCount = trains.stream().filter(TrainScheduleService.TrainDeparture::isDelayed).count();
        boolean hasLiveApi = trains.stream().anyMatch(TrainScheduleService.TrainDeparture::isLiveApi);

        if (delayedCount > 0) {
            trainDelaySummaryBanner.setBackground(new Color(0xFEF2F2));
            trainDelaySummaryBanner.setForeground(ACCENT_RED);
            trainDelaySummaryBanner.setBorder(new CompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xFECACA)),
                    new EmptyBorder(4, 8, 4, 8)
            ));
            trainDelaySummaryBanner.setText("⚠ [" + dirContextLabel + "] 지연 " + delayedCount + "편 감지!");
        } else if (hasLiveApi) {
            trainDelaySummaryBanner.setBackground(new Color(0xECFDF5));
            trainDelaySummaryBanner.setForeground(new Color(0x047857));
            trainDelaySummaryBanner.setBorder(new CompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xA7F3D0)),
                    new EmptyBorder(4, 8, 4, 8)
            ));
            trainDelaySummaryBanner.setText("✓ [실시간 연동 · " + dirContextLabel + "] 정시 운행");
        } else {
            trainDelaySummaryBanner.setBackground(new Color(0xF1F5F9));
            trainDelaySummaryBanner.setForeground(new Color(0x334155));
            trainDelaySummaryBanner.setBorder(new CompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xCBD5E1)),
                    new EmptyBorder(4, 8, 4, 8)
            ));
            trainDelaySummaryBanner.setText("ℹ [정기 시간표 · " + dirContextLabel + "] 감지된 지연 없음");
        }

        if (trains.isEmpty()) {
            JLabel emptyLbl = new JLabel("해당 방향의 남은 열차 운행 정보가 없습니다.");
            emptyLbl.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
            emptyLbl.setForeground(Color.GRAY);
            emptyLbl.setBorder(new EmptyBorder(16, 12, 16, 12));
            trainListBox.add(emptyLbl);
        } else {
            LocalTime baseTime = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
            for (int i = 0; i < trains.size(); i++) {
                TrainScheduleService.TrainDeparture t = trains.get(i);
                JPanel row = new JPanel(new BorderLayout(6, 0));
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
                row.setPreferredSize(new Dimension(355, 32));
                row.setBorder(new CompoundBorder(
                        new MatteBorder(0, 0, 1, 0, new Color(0xE2E8F0)),
                        new EmptyBorder(4, 8, 4, 8)
                ));
                row.setToolTipText(t.statusMsg());

                if (t.isDelayed()) {
                    row.setBackground(new Color(0xFEF2F2));
                } else if (t.isLiveApi()) {
                    row.setBackground(new Color(0xF0FDF4));
                } else {
                    row.setBackground(i % 2 == 0 ? Color.WHITE : new Color(0xF8FAFC));
                }

                JPanel leftBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
                leftBox.setOpaque(false);

                JLabel badge = new JLabel(t.trainType(), SwingConstants.CENTER);
                badge.setOpaque(true);
                badge.setFont(new Font("맑은 고딕", Font.BOLD, 10));
                badge.setForeground(Color.WHITE);
                badge.setBorder(new EmptyBorder(2, 5, 2, 5));
                if (t.trainType().contains("급행")) {
                    badge.setBackground(ACCENT_RED);
                } else if (t.trainType().contains("KTX")) {
                    badge.setBackground(new Color(0x1E3A8A));
                } else if (t.trainType().contains("ITX") || t.trainType().contains("무궁화")) {
                    badge.setBackground(PRIMARY_TEAL);
                } else {
                    badge.setBackground(new Color(0x0284C7));
                }

                String dirTag = "하행".equals(t.direction()) ? "하행·서울→천안" : "상행·천안→서울";
                JLabel destLbl = new JLabel(t.destination() + "행 (" + dirTag + ")");
                destLbl.setFont(new Font("맑은 고딕", Font.BOLD, 11));
                destLbl.setForeground(new Color(30, 41, 59));

                leftBox.add(badge);
                leftBox.add(destLbl);

                long minsLeft = Math.max(0, Duration.between(baseTime, t.depTime()).toMinutes());
                String timeText;
                if (t.isDelayed()) {
                    timeText = t.depTime().format(HM) + " [+" + t.delayMinutes() + "분 지연]";
                } else if (t.isLiveApi()) {
                    timeText = t.depTime().format(HM) + " (" + minsLeft + "분 후 · 실시간)";
                } else {
                    timeText = t.depTime().format(HM) + " (" + minsLeft + "분 후)";
                }

                JLabel timeLbl = new JLabel(timeText);
                timeLbl.setFont(new Font("맑은 고딕", Font.BOLD, 11));
                if (t.isDelayed()) {
                    timeLbl.setForeground(ACCENT_RED);
                } else if (t.isLiveApi()) {
                    timeLbl.setForeground(new Color(0x047857));
                } else {
                    timeLbl.setForeground(PRIMARY_TEAL);
                }

                row.add(leftBox, BorderLayout.WEST);
                row.add(timeLbl, BorderLayout.EAST);
                trainListBox.add(row);
            }
        }

        trainListBox.revalidate();
        trainListBox.repaint();
    }

    private static class CongestionBarRenderer extends JPanel implements javax.swing.table.TableCellRenderer {
        private double ratio = 0.0;
        private Level level = Level.RELAXED;
        private Color rowBg = Color.WHITE;

        CongestionBarRenderer() {
            setOpaque(true);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            if (value instanceof Double d) {
                this.ratio = d;
                this.level = Level.of(d);
            }
            this.rowBg = isSelected ? table.getSelectionBackground()
                    : (row % 2 == 0 ? Color.WHITE : new Color(0xF8FAFC));
            setBackground(rowBg);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            int padL = 10, padR = 46;
            int barW = Math.max(30, w - padL - padR);
            int barH = 14;
            int barY = (h - barH) / 2;

            g.setColor(new Color(0xE2E8F0));
            g.fillRoundRect(padL, barY, barW, barH, 8, 8);

            double maxScale = 1.40;
            double clamped = Math.min(ratio, maxScale);
            int fillW = (int) Math.round((clamped / maxScale) * barW);
            if (fillW > 0) {
                g.setColor(level.color);
                g.fillRoundRect(padL, barY, fillW, barH, 8, 8);
            }

            int capX = padL + (int) Math.round((1.0 / maxScale) * barW);
            g.setColor(new Color(0x475569));
            g.drawLine(capX, barY - 2, capX, barY + barH + 2);

            g.setColor(new Color(30, 41, 59));
            g.setFont(new Font("맑은 고딕", Font.BOLD, 12));
            String pctText = Math.round(ratio * 100) + "%";
            g.drawString(pctText, padL + barW + 8, barY + barH - 2);

            g.dispose();
        }
    }

    private static class LevelBadgeRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            lbl.setHorizontalAlignment(SwingConstants.CENTER);
            lbl.setFont(new Font("맑은 고딕", Font.BOLD, 12));
            lbl.setForeground(Color.WHITE);

            String text = (value != null) ? value.toString() : "";
            if ("혼잡".equals(text)) lbl.setBackground(Level.FULL.color);
            else if ("보통".equals(text)) lbl.setBackground(Level.NORMAL.color);
            else lbl.setBackground(Level.RELAXED.color);

            return lbl;
        }
    }

    private void refreshLiveStatus(LocalDateTime now) {
        LocalDate d = now.toLocalDate();
        LocalTime nowTime = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        Direction currentDir = dir();
        String activeRoute = Timetable.getActiveRouteName();
        String routeDirLabel = Timetable.getRouteWithDirectionLabel(currentDir);
        String routePath = Timetable.getRoutePathText(activeRoute, currentDir);
        int cap = Timetable.getActiveCapacity();

        liveRouteBadgeLabel.setText(routeDirLabel);
        liveRoutePathLabel.setText(routePath);
        liveTableBorder.setTitle("이후 출발편 예상 혼잡도 | " + routeDirLabel + " (" + routePath + ")");

        liveScheduleModel.setRowCount(0);
        LocalTime nextDep = null;

        List<LocalTime> deps = Timetable.departures(d);
        for (LocalTime dep : deps) {
            if (dep.isBefore(nowTime)) continue;
            if (nextDep == null) nextDep = dep;

            long minsLeft = Duration.between(nowTime, dep).toMinutes();
            Optional<Predictor.Prediction> po = predictor.predict(d, dep, currentDir);
            if (po.isEmpty()) continue;
            Predictor.Prediction p = po.get();

            String note = p.live() ? "실측CSV"
                    : (p.level() == Level.FULL ? "피크"
                    : (p.level() == Level.NORMAL ? "원활" : "여유"));

            boolean unionStop = (currentDir == Direction.FROM_CAMPUS)
                    && Timetable.isStudentUnionStop(activeRoute, d.getDayOfWeek(), dep);
            String depText = unionStop ? "<" + dep.format(HM) + ">" : dep.format(HM);

            liveScheduleModel.addRow(new Object[]{
                    depText,
                    routeDirLabel,
                    minsLeft == 0 ? "곧 출발" : minsLeft + "분",
                    Math.round(p.demand()) + "명 / " + cap + "명",
                    p.ratio(),
                    p.level().label,
                    note
            });
        }

        if (nextDep == null) {
            liveHeroTitleLabel.setText("금일 " + currentDir.label + " 운행 종료");
            liveCountdownLabel.setText("");
            liveHeroSubLabel.setForeground(Color.GRAY);
            liveHeroSubLabel.setText("오늘 예정된 " + currentDir.label + " 셔틀버스가 모두 운행을 마쳤습니다.");
            liveHeroTipLabel.setText("내일 첫차 시간표는 '노선별 시간표 (DB)' 탭에서 확인하실 수 있습니다.");
            refreshEdgeSidebar(now);
            return;
        }

        final LocalTime targetDep = nextDep;
        Duration remain = Duration.between(now, LocalDateTime.of(d, targetDep));
        long totalSecs = Math.max(0, remain.getSeconds());
        long mins = totalSecs / 60;
        long secs = totalSecs % 60;

        boolean nextUnion = (currentDir == Direction.FROM_CAMPUS)
                && Timetable.isStudentUnionStop(activeRoute, d.getDayOfWeek(), targetDep);
        String nextDepDisplay = nextUnion ? "<" + targetDep.format(HM) + ">" : targetDep.format(HM);

        liveHeroTitleLabel.setText("다음 셔틀 " + nextDepDisplay + " [" + routeDirLabel + "] · " + mins + "분 후 출발");
        liveCountdownLabel.setText(String.format("(%02d분 %02d초 남음)", mins, secs));

        predictor.predict(d, targetDep, currentDir).ifPresent(p -> {
            liveHeroSubLabel.setForeground(p.level().color);
            liveHeroSubLabel.setText(String.format("%s — 예상 수요 %d명 / 정원 %d명 (%d%%)%s",
                    p.level().label, Math.round(p.demand()), cap, Math.round(p.ratio() * 100),
                    p.live() ? " [CSV 실측 반영]" : ""));

            if (p.level().atLeast(Level.FULL)) {
                Optional<Predictor.Prediction> alt = predictor.betterSlot(d, targetDep, currentDir);
                liveHeroTipLabel.setText(alt.map(a -> String.format("혼잡이 예상됩니다. 일찍 줄을 서거나 인접 여유 시간대(%s 출발, %s %d%%)를 고려하세요.",
                        a.time().format(HM), a.level().label, Math.round(a.ratio() * 100)))
                        .orElse("혼잡이 예상됩니다. 일찍 줄을 서거나 다른 시간대를 고려하세요."));
            } else if (p.level() == Level.NORMAL) {
                liveHeroTipLabel.setText("보통 수준의 탑승객이 예상됩니다. 출발 5분 전 정류장 도착을 권장합니다.");
            } else {
                liveHeroTipLabel.setText("여유로운 탑승이 예상됩니다. 바로 탑승 가능합니다.");
            }
        });

        refreshEdgeSidebar(now);
    }

    // 시간대별 예측 막대그래프 탭
    private JPanel buildChartTab() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(Color.WHITE);
        panel.setBorder(new EmptyBorder(10, 14, 10, 14));

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        topBar.setBackground(Color.WHITE);

        topBar.add(new JLabel("예측 날짜:"));
        topBar.add(chartMonthSpinner);
        topBar.add(new JLabel("월"));
        topBar.add(chartDaySpinner);
        topBar.add(new JLabel("일"));

        JButton queryBtn = new JButton("조회");
        queryBtn.setBackground(PRIMARY_TEAL);
        queryBtn.setForeground(Color.WHITE);
        queryBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        queryBtn.setFocusPainted(false);
        queryBtn.addActionListener(e -> refreshChart());

        fullRangeBtn.setBackground(PRIMARY_TEAL);
        fullRangeBtn.setForeground(Color.WHITE);
        fullRangeBtn.setFont(new Font("맑은 고딕", Font.BOLD, 12));
        fullRangeBtn.setFocusPainted(false);
        fullRangeBtn.addActionListener(e -> {
            if (fullRangeBtn.isSelected()) {
                fullRangeBtn.setText("전체 시간표 (08~22시)");
                chart.showAllHours();
            } else {
                fullRangeBtn.setText("피크 시간대 집중 보기");
                chart.setDirectionFilter(dir());
            }
            refreshChart();
        });

        JLabel hintLabel = new JLabel("  (막대 위에 마우스를 올리면 상세 값이 표시됩니다)");
        hintLabel.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        hintLabel.setForeground(Color.DARK_GRAY);

        topBar.add(queryBtn);
        topBar.add(fullRangeBtn);
        topBar.add(hintLabel);

        chartSummary.setFont(new Font("맑은 고딕", Font.PLAIN, 12));
        chartSummary.setBorder(new EmptyBorder(6, 4, 4, 4));

        panel.add(topBar, BorderLayout.NORTH);
        panel.add(chart, BorderLayout.CENTER);
        panel.add(chartSummary, BorderLayout.SOUTH);
        return panel;
    }

    private Direction dir() {
        Direction selected = (Direction) dirCombo.getSelectedItem();
        return (selected != null) ? selected : Direction.TO_CAMPUS;
    }

    private void applySpeed() {
        String s = (String) speedCombo.getSelectedItem();
        if (s == null) return;
        if (s.contains("10x")) clock.setSpeed(10);
        else if (s.contains("120x")) clock.setSpeed(120);
        else if (s.contains("300x")) clock.setSpeed(300);
        else if (s.contains("일시정지")) clock.setSpeed(0);
        else clock.setSpeed(1);
    }

    private void applySimulatedDateTime() {
        int y = (Integer) simYearSpinner.getValue();
        int m = (Integer) simMonthSpinner.getValue();
        int d = (Integer) simDaySpinner.getValue();

        Date timeVal = (Date) simTimeSpinner.getValue();
        LocalTime lt = timeVal.toInstant().atZone(ZoneId.systemDefault()).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime target = LocalDateTime.of(LocalDate.of(y, m, d), lt);

        clock.setSimulatedTime(target);
        chartMonthSpinner.setValue(m);
        chartDaySpinner.setValue(d);

        alerts.resetSent();
        alerts.ignorePastTimes(target);

        refreshAll();
    }

    private void resetToRealNow() {
        clock.resetToRealTime();
        speedCombo.setSelectedIndex(0);
        LocalDateTime now = clock.now();
        simYearSpinner.setValue(now.getYear());
        simMonthSpinner.setValue(now.getMonthValue());
        simDaySpinner.setValue(now.getDayOfMonth());
        simTimeSpinner.setValue(Date.from(now.atZone(ZoneId.systemDefault()).toInstant()));
        chartMonthSpinner.setValue(now.getMonthValue());
        chartDaySpinner.setValue(now.getDayOfMonth());

        alerts.resetSent();
        alerts.ignorePastTimes(now);

        refreshAll();
    }

    private void tick() {
        LocalDateTime now = clock.now();
        updateHeaderStatus(now);
        refreshLiveStatus(now);
        alerts.check(now, dir());
    }

    private void updateHeaderStatus(LocalDateTime now) {
        LocalDate d = now.toLocalDate();
        Weather wx = weather.at(d, now.toLocalTime());
        AcademicCalendar.Period per = AcademicCalendar.periodOf(d);

        weatherBadge.setText("아산 날씨 " + wx.label);
        periodBadge.setText("학사일정 " + per.label());
        clockLabel.setText(now.format(CLOCK_FMT));
        activeRouteHeaderBadge.setText("[" + Timetable.getRouteWithDirectionLabel(dir()) + "]");
    }

    public void refreshAll() {
        LocalDateTime now = clock.now();
        updateHeaderStatus(now);
        refreshLiveStatus(now);
        refreshChart();
        if (historyDataPanel != null) {
            historyDataPanel.reloadTable();
        }
        if (assistantPanel != null) {
            assistantPanel.reloadFavoriteTimes();
        }
    }

    private void refreshChart() {
        int year = (Integer) simYearSpinner.getValue();
        int month = (Integer) chartMonthSpinner.getValue();
        int day = (Integer) chartDaySpinner.getValue();

        LocalDate d = LocalDate.of(year, month, day);
        DayOfWeek dow = d.getDayOfWeek();
        boolean isWeekend = (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY);
        AcademicCalendar.Period per = AcademicCalendar.periodOf(d);

        List<Predictor.Prediction> data = new ArrayList<>();
        for (LocalTime t : Timetable.chartSlots(d)) {
            predictor.predict(d, t, dir()).ifPresent(data::add);
        }

        LocalDateTime now = clock.now();
        LocalTime marker = null;
        if (d.equals(now.toLocalDate())) {
            marker = Timetable.chartSlots(d).stream()
                    .filter(t -> !t.isBefore(now.toLocalTime().truncatedTo(ChronoUnit.MINUTES)))
                    .findFirst().orElse(null);
        }

        if (fullRangeBtn.isSelected() || isWeekend
                || per == AcademicCalendar.Period.VACATION
                || per == AcademicCalendar.Period.MOVE_OUT_DAY) {
            chart.showAllHours();
        } else {
            chart.setDirectionFilter(dir());
        }
        chart.setData(data, marker, "");

        if (data.isEmpty()) {
            chartSummary.setText(" ");
            return;
        }
        Predictor.Prediction peak = Collections.max(data, Comparator.comparingDouble(Predictor.Prediction::ratio));
        StringBuilder full = new StringBuilder();
        LocalTime s = null, prev = null;
        for (Predictor.Prediction p : data) {
            if (p.level() == Level.FULL) {
                if (s == null) s = p.time();
                prev = p.time();
            } else if (s != null) {
                full.append(range(s, prev)).append("  ");
                s = null;
            }
        }
        if (s != null) full.append(range(s, prev));

        String patternNote = "";
        if (per == AcademicCalendar.Period.VACATION) {
            patternNote = " · <font color='#006A79'><b>[동계 방학 축소운행 (12/15~03/01)]</b> 방학 시간표(09~18시) 적용</font>";
        } else if (per == AcademicCalendar.Period.MOVE_OUT_DAY) {
            patternNote = " · <font color='#D31945'><b>[12/14 기말종료 · 기숙사 퇴소일]</b> 등교 한산 · 하교 15시 및 17~18시 만차 예상</font>";
        } else if (isWeekend) {
            patternNote = " · <font color='#006A79'><b>[주말 운행 패턴]</b> 전반적으로 여유로움</font>";
        }

        chartSummary.setText("<html>&nbsp;" + d + " (" + dow.getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")"
                + " · 적용 노선: <b>" + Timetable.getRouteWithDirectionLabel(dir()) + "</b> · " + per.label()
                + " · 날씨 " + weather.at(d, LocalTime.NOON).label + patternNote
                + "<br>&nbsp;가장 혼잡한 편: <b>" + peak.time().format(HM) + "</b> (" + Math.round(peak.ratio() * 100) + "%)"
                + " · 만차 예상 시간: " + (full.length() == 0 ? "없음" : full) + "</html>");
    }

    private String range(LocalTime start, LocalTime end) {
        return start.equals(end) ? start.format(HM) : start.format(HM) + "~" + end.format(HM);
    }
}