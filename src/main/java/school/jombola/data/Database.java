package school.jombola.data;

import org.sqlite.SQLiteConfig;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

class Database {
    private final String url;

    Database(Path file) {
        url = "jdbc:sqlite:" + file.toAbsolutePath();
    }

    Connection connect() throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        return DriverManager.getConnection(url, config.toProperties());
    }

    void initialize() throws SQLException {
        try (Connection connection = connect();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS books (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        title TEXT NOT NULL CHECK (length(trim(title)) > 0),
                        author TEXT NOT NULL CHECK (length(trim(author)) > 0),
                        copies INTEGER NOT NULL CHECK (copies >= 0)
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS loans (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        book_id INTEGER REFERENCES books(id) ON DELETE SET NULL,
                        book_title TEXT NOT NULL,
                        book_author TEXT NOT NULL,
                        borrower TEXT NOT NULL CHECK (length(trim(borrower)) > 0),
                        borrowed_on TEXT NOT NULL,
                        due_on TEXT NOT NULL CHECK (due_on >= borrowed_on),
                        returned_on TEXT CHECK (returned_on >= borrowed_on)
                    )
                    """);
            statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS active_loans_by_book
                    ON loans (book_id) WHERE returned_on IS NULL
                    """);
        }
    }
}
