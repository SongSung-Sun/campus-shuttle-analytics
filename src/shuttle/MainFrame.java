package shuttle;

import javax.swing.*;

// 프로그램 최상위 프레임 창
public final class MainFrame extends JFrame {
    public MainFrame() {
        super("셔틀버스 혼잡도 프로그램");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        // 창 좌측 상단 및 작업표시줄 아이콘을 셔틀버스 그림으로 설정
        setIconImage(BusIcon.createWindowImage(64));

        setContentPane(new MainPanel());
        pack();
        setLocationRelativeTo(null);
    }
}