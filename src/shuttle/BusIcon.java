package shuttle;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

// 외부 이미지 리소스 없이 고선명 셔틀버스 그래픽 아이콘을 생성하는 유틸리티
public final class BusIcon implements Icon {

    private static final Color PRIMARY_TEAL = new Color(0x006A79);
    private static final Color ACCENT_RED = new Color(0xD31945);

    private final int width;
    private final int height;
    private final boolean withBadgeBg;

    public BusIcon(int width, int height, boolean withBadgeBg) {
        this.width = width;
        this.height = height;
        this.withBadgeBg = withBadgeBg;
    }

    @Override
    public int getIconWidth() {
        return width;
    }

    @Override
    public int getIconHeight() {
        return height;
    }

    @Override
    public void paintIcon(Component c, Graphics g0, int x, int y) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(x, y);

        int pad = 2;
        int w = width - pad * 2;
        int h = height - pad * 2;

        if (withBadgeBg) {
            g.setColor(new Color(0xEEF6F7));
            g.fill(new RoundRectangle2D.Double(pad, pad, w, h, 12, 12));
            g.setColor(PRIMARY_TEAL);
            g.setStroke(new BasicStroke(1.8f));
            g.draw(new RoundRectangle2D.Double(pad, pad, w, h, 12, 12));
        }

        // 버스 차체 영역 계산
        int bx = pad + (int) (w * 0.14);
        int by = pad + (int) (h * 0.18);
        int bw = (int) (w * 0.72);
        int bh = (int) (h * 0.56);

        // 차체 메인 (청록색)
        g.setColor(PRIMARY_TEAL);
        g.fill(new RoundRectangle2D.Double(bx, by, bw, bh, 8, 8));

        // 하단 포인트 띠 (레드)
        g.setColor(ACCENT_RED);
        g.fillRect(bx + 1, by + (int) (bh * 0.66), bw - 2, Math.max(3, (int) (bh * 0.16)));

        // 앞유리창
        g.setColor(Color.WHITE);
        int wx = bx + (int) (bw * 0.12);
        int wy = by + (int) (bh * 0.18);
        int ww = (int) (bw * 0.76);
        int wh = (int) (bh * 0.38);
        g.fill(new RoundRectangle2D.Double(wx, wy, ww, wh, 4, 4));

        // 창문 중앙 프레임
        g.setColor(PRIMARY_TEAL);
        g.fillRect(wx + ww / 2 - 1, wy, 2, wh);

        // 헤드라이트 좌/우
        g.setColor(new Color(0xFACC15));
        int lightR = Math.max(3, (int) (bw * 0.11));
        g.fillOval(bx + (int) (bw * 0.14), by + (int) (bh * 0.80), lightR, lightR);
        g.fillOval(bx + bw - (int) (bw * 0.14) - lightR, by + (int) (bh * 0.80), lightR, lightR);

        // 바퀴 좌/우
        g.setColor(new Color(0x1E293B));
        int wheelW = Math.max(4, (int) (bw * 0.16));
        int wheelH = Math.max(4, (int) (h * 0.12));
        g.fillRoundRect(bx + (int) (bw * 0.14), by + bh - 1, wheelW, wheelH, 3, 3);
        g.fillRoundRect(bx + bw - (int) (bw * 0.14) - wheelW, by + bh - 1, wheelW, wheelH, 3, 3);

        g.dispose();
    }

    // JFrame.setIconImage()에 등록할 Image 객체 생성
    public static Image createWindowImage(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        new BusIcon(size, size, true).paintIcon(null, g, 0, 0);
        g.dispose();
        return img;
    }
}