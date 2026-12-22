package school.jombola.data;

import school.jombola.model.Book;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class BookDAO {
    private final Database database;

    public BookDAO(Path databasePath) {
        database = new Database(databasePath);
    }

    public void initialize() throws SQLException {
        database.initialize();
    }

    public List<Book> findAll() throws SQLException {
        String sql = """
                SELECT b.id, b.title, b.author, b.copies,
                    (SELECT COUNT(*) FROM loans l
                     WHERE l.book_id = b.id AND l.returned_on IS NULL) AS active_loans
                FROM books b ORDER BY b.title COLLATE NOCASE, b.id
                """;
        List<Book> books = new ArrayList<>();
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                books.add(new Book(rows.getLong("id"), rows.getString("title"),
                        rows.getString("author"), rows.getInt("copies"), rows.getInt("active_loans")));
            }
        }
        return books;
    }

    public void insert(Book book) throws SQLException {
        String sql = "INSERT INTO books (title, author, copies) VALUES (?, ?, ?)";
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, book.title());
            statement.setString(2, book.author());
            statement.setInt(3, book.copies());
            statement.executeUpdate();
        }
    }

    public void update(Book book) throws SQLException {
        String sql = """
                UPDATE books SET title = ?, author = ?, copies = ?
                WHERE id = ? AND ? >= (
                    SELECT COUNT(*) FROM loans WHERE book_id = books.id AND returned_on IS NULL
                )
                """;
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, book.title());
            statement.setString(2, book.author());
            statement.setInt(3, book.copies());
            statement.setLong(4, book.id());
            statement.setInt(5, book.copies());
            if (statement.executeUpdate() == 0) {
                throw new SQLException("The book is missing or the stock is below its active loan count.");
            }
        }
    }

    public void delete(long id) throws SQLException {
        String sql = """
                DELETE FROM books WHERE id = ? AND NOT EXISTS (
                    SELECT 1 FROM loans WHERE book_id = books.id AND returned_on IS NULL
                )
                """;
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            if (statement.executeUpdate() == 0) {
                throw new SQLException("The book is missing or has active loans. Return all copies before deleting.");
            }
        }
    }
}
