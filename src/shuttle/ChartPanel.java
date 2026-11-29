package shuttle;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 시간대별 혼잡도 예측 막대그래프 패널
public class ChartPanel extends JPanel {

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);
    private static final Set<Integer> TARGET_HOURS = new HashSet<>(Arrays.asList(8, 9, 10, 11, 12, 15, 18, 22));

    private List<Predictor.Prediction> allItems = Collections.emptyList();
    private List<Predictor.Prediction> viewItems = Collections.emptyList();
    private LocalTime nextMarker;
    private String emptyMessage = "데이터가 없습니다.";
    private int hoverIndex = -1;
    private int filterMode = 0;

    public ChartPanel() {
        setBackground(Color.WHITE);
        setToolTipText("");

        // 마우스 이동 시 막대 위 상세 툴팁 표시
        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int idx = findBarIndexAt(e.getX(), e.getY());
                if (idx != hoverIndex) {
                    hoverIndex = idx;
                    repaint();
                }
                if (idx >= 0 && idx < viewItems.size()) {
                    Predictor.Prediction p = viewItems.get(idx);
                    setToolTipText(String.format("<html><b>%s 출발</b><br>예상 수요: %d명 / 정원 %d명<br>혼잡률: %d%% (%s)</html>",
                            p.time().format(HM),
                            Math.round(p.demand()),
                            Timetable.CAPACITY,
                            Math.round(p.ratio() * 100),
                            p.level().label));
                } else {
                    setToolTipText(null);
                }
            }
        });
    }

    public void setDirectionFilter(Direction dir) {
        if (dir == null) this.filterMode = 0;
        else if (dir == Direction.TO_CAMPUS) this.filterMode = 1;
        else this.filterMode = 2;
        applyFilter();
        repaint();
    }

    public void showAllHours() {
        this.filterMode = 0;
        applyFilter();
        repaint();
    }

    public void setData(List<Predictor.Prediction> data, LocalTime marker, String emptyMsg) {
        this.allItems = (data != null) ? new ArrayList<>(data) : Collections.emptyList();
        this.nextMarker = marker;
        this.emptyMessage = (emptyMsg != null && !emptyMsg.isBlank()) ? emptyMsg : "표시할 시간대 데이터가 없습니다.";
        this.hoverIndex = -1;
        applyFilter();
        repaint();
    }

    private void applyFilter() {
        List<Predictor.Prediction> filtered = new ArrayList<>();
        for (Predictor.Prediction p : allItems) {
            int h = p.time().getHour();
            int m = p.time().getMinute();
            if (filterMode == 1) {
                if (h >= 8 && h <= 11) filtered.add(p);
            } else if (filterMode == 2) {
                if (h >= 12 && h <= 18) filtered.add(p);
            } else {
                if ((h >= 8 && h <= 21) || (h == 22 && m == 0)) filtered.add(p);
            }
        }
        this.viewItems = filtered;
    }

    private double visualRatio(Predictor.Prediction p) {
        double r = p.ratio();
        return (p.level() == Level.FULL) ? Math.max(r, 1.00) : Math.min(r, 0.96);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();

        if (viewItems.isEmpty()) {
            g.setColor(Color.GRAY);
            g.setFont(getFont().deriveFont(Font.BOLD, 14f));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(emptyMessage, (w - fm.stringWidth(emptyMessage)) / 2, h / 2);
            g.dispose();
            return;
        }

        int padL = 56, padR = 28, padT = 32, padB = 46;
        int plotW = w - padL - padR;
        int plotH = h - padT - padB;
        if (plotW <= 20 || plotH <= 20) {
            g.dispose();
            return;
        }

        double maxRatio = 1.45;
        String scopeText = switch (filterMode) {
            case 1 -> "표시 구간: 등교 시간표 (08:00 ~ 11:59)";
            case 2 -> "표시 구간: 하교 시간표 (12:00 ~ 18:59)";
            default -> "표시 구간: 전체 시간표 (08:00 ~ 22:00)";
        };
        g.setColor(PRIMARY_TEAL);
        g.setFont(getFont().deriveFont(Font.BOLD, 12f));
        g.drawString(scopeText, padL, 19);

        // Y축 눈금 및 정원 100% 기준선 그리기
        g.setFont(getFont().deriveFont(Font.PLAIN, 11f));
        for (double pct : new double[]{0.0, 0.5, 1.0, 1.4}) {
            int y = padT + plotH - (int) Math.round((pct / maxRatio) * plotH);
            if (Math.abs(pct - 1.0) < 0.001) {
                Stroke old = g.getStroke();
                g.setColor(ACCENT_RED);
                g.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{6f, 4f}, 0));
                g.drawLine(padL, y, padL + plotW, y);
                g.setStroke(old);

                g.setFont(getFont().deriveFont(Font.BOLD, 11f));
                g.drawString("정원 100%", 4, y + 4);
                g.setFont(getFont().deriveFont(Font.PLAIN, 11f));
            } else {
                g.setColor(new Color(0xEAECEF));
                g.drawLine(padL, y, padL + plotW, y);
                g.setColor(Color.DARK_GRAY);
                g.drawString(Math.round(pct * 100) + "%", 14, y + 4);
            }
        }

        // 막대 그래프 그리기
        int n = viewItems.size();
        double step = (double) plotW / n;
        int barW = Math.max(4, Math.min(28, (int) Math.round(step * 0.68)));

        Set<Integer> labeledHours = new HashSet<>();
        int lastLabelX = -100;

        for (int i = 0; i < n; i++) {
            Predictor.Prediction p = viewItems.get(i);
            double vr = visualRatio(p);
            int barH = Math.max(3, (int) Math.round((Math.min(vr, maxRatio) / maxRatio) * plotH));

            int cx = padL + (int) Math.round((i + 0.5) * step);
            int bx = cx - barW / 2;
            int by = padT + plotH - barH;

            g.setColor(p.level().color);
            g.fillRoundRect(bx, by, barW, barH, 6, 6);

            if (i == hoverIndex) {
                g.setColor(new Color(0x1E293B));
                g.setStroke(new BasicStroke(2f));
                g.drawRoundRect(bx - 1, by - 1, barW + 2, barH + 2, 6, 6);
                g.setStroke(new BasicStroke(1f));
            }

            if (nextMarker != null && p.time().equals(nextMarker)) {
                g.setColor(ACCENT_RED);
                g.fillOval(cx - 4, padT - 10, 8, 8);
            }

            int hour = p.time().getHour();
            if (TARGET_HOURS.contains(hour) && !labeledHours.contains(hour)) {
                labeledHours.add(hour);
                String label = hour + "시";
                FontMetrics fm = g.getFontMetrics();
                int lw = fm.stringWidth(label);
                if (cx - lastLabelX >= lw + 6) {
                    g.setColor(new Color(0x1E293B));
                    g.setFont(getFont().deriveFont(Font.BOLD, 11f));
                    g.drawString(label, cx - lw / 2, padT + plotH + 18);
                    g.setColor(Color.GRAY);
                    g.drawLine(cx, padT + plotH, cx, padT + plotH + 5);
                    lastLabelX = cx;
                }
            }
        }

        g.setColor(new Color(0x94A3B8));
        g.drawLine(padL, padT + plotH, padL + plotW, padT + plotH);
        g.dispose();
    }

    private int findBarIndexAt(int mx, int my) {
        if (viewItems.isEmpty()) return -1;
        int padL = 56, padR = 28, padT = 32, padB = 46;
        int plotW = getWidth() - padL - padR;
        int plotH = getHeight() - padT - padB;
        if (mx < padL || mx > padL + plotW || my < padT || my > padT + plotH) return -1;

        int idx = (int) ((mx - padL) / ((double) plotW / viewItems.size()));
        return (idx >= 0 && idx < viewItems.size()) ? idx : -1;
    }
}