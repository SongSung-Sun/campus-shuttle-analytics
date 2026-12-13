package shuttle;

import java.io.FileInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public final class DBConfig {

    private DBConfig() {}

    public static Connection getConnection() throws SQLException {
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream("config.properties")) {
            props.load(fis);
        } catch (IOException ignored) {
        }

        String url = props.getProperty("db.url",
                "jdbc:mysql://localhost:3306/sunmoon_shuttle?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul&characterEncoding=UTF-8");
        String user = props.getProperty("db.user", "root");
        String password = props.getProperty("db.password", "gyg1320");

        return DriverManager.getConnection(url, user, password);
    }
}