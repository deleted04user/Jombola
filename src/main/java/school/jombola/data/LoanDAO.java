package school.jombola.data;

import school.jombola.model.Loan;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class LoanDAO {
    private final Database database;

    public LoanDAO(Path databasePath) {
        database = new Database(databasePath);
    }

    public List<Loan> findAll() throws SQLException {
        String sql = """
                SELECT * FROM loans
                ORDER BY returned_on IS NOT NULL, due_on, id DESC
                """;
        List<Loan> loans = new ArrayList<>();
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                long bookId = rows.getLong("book_id");
                Long linkedBook = rows.wasNull() ? null : bookId;
                String returnedOn = rows.getString("returned_on");
                loans.add(new Loan(rows.getLong("id"), linkedBook, rows.getString("book_title"),
                        rows.getString("book_author"), rows.getString("borrower"),
                        LocalDate.parse(rows.getString("borrowed_on")),
                        LocalDate.parse(rows.getString("due_on")),
                        returnedOn == null ? null : LocalDate.parse(returnedOn)));
            }
        }
        return loans;
    }

    public void borrow(long bookId, String borrower, LocalDate borrowedOn, LocalDate dueOn) throws SQLException {
        if (borrower == null || borrower.isBlank()) {
            throw new IllegalArgumentException("Enter the borrower's name.");
        }
        if (borrowedOn == null || dueOn == null || dueOn.isBefore(borrowedOn)) {
            throw new IllegalArgumentException("Choose a due date on or after the loan date.");
        }

        // The stock check and insertion are one SQL statement, so concurrent loans cannot oversell.
        String sql = """
                INSERT INTO loans (book_id, book_title, book_author, borrower, borrowed_on, due_on)
                SELECT b.id, b.title, b.author, ?, ?, ? FROM books b
                WHERE b.id = ? AND b.copies > (
                    SELECT COUNT(*) FROM loans l WHERE l.book_id = b.id AND l.returned_on IS NULL
                )
                """;
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, borrower.strip());
            statement.setString(2, borrowedOn.toString());
            statement.setString(3, dueOn.toString());
            statement.setLong(4, bookId);
            if (statement.executeUpdate() == 0) {
                throw new SQLException("This book is missing or has no available copies.");
            }
        }
    }

    public void returnLoan(long loanId, LocalDate returnedOn) throws SQLException {
        if (returnedOn == null) {
            throw new IllegalArgumentException("A return date is required.");
        }
        String sql = """
                UPDATE loans SET returned_on = ?
                WHERE id = ? AND returned_on IS NULL AND borrowed_on <= ?
                """;
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, returnedOn.toString());
            statement.setLong(2, loanId);
            statement.setString(3, returnedOn.toString());
            if (statement.executeUpdate() == 0) {
                throw new SQLException("The loan is missing, already returned or the return date is invalid.");
            }
        }
    }

    public int countOverdue(LocalDate today) throws SQLException {
        String sql = "SELECT COUNT(*) FROM loans WHERE returned_on IS NULL AND due_on < ?";
        try (Connection connection = database.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, today.toString());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        }
    }
}
