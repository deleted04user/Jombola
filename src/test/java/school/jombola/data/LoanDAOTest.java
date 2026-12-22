package school.jombola.data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import school.jombola.model.Book;
import school.jombola.model.Loan;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class LoanDAOTest {
    @TempDir
    Path directory;
    private Path databaseFile;
    private BookDAO books;
    private LoanDAO loans;
    private final LocalDate today = LocalDate.of(2026, 1, 15);

    @BeforeEach
    void setup() throws SQLException {
        databaseFile = directory.resolve("library.db");
        books = new BookDAO(databaseFile);
        loans = new LoanDAO(databaseFile);
        books.initialize();
    }

    private long addBook(int copies) throws SQLException {
        books.insert(new Book(0, "Java Basics", "School", copies));
        return books.findAll().get(0).id();
    }

    @Test
    void loanAndReturnUpdateAvailabilityAndPersistHistory() throws SQLException {
        long bookId = addBook(2);
        loans.borrow(bookId, " Lina ", today, today.plusDays(14));
        assertEquals(1, books.findAll().get(0).availableCopies());
        loans.borrow(bookId, "Adam", today, today.plusDays(7));
        assertEquals(0, books.findAll().get(0).availableCopies());
        assertFalse(books.findAll().get(0).isAvailable());
        assertThrows(SQLException.class, () -> loans.borrow(bookId, "Third", today, today));

        LoanDAO reopenedLoans = new LoanDAO(databaseFile);
        BookDAO reopenedBooks = new BookDAO(databaseFile);
        List<Loan> history = reopenedLoans.findAll();
        assertEquals(2, history.size());
        Loan lina = history.stream().filter(loan -> loan.borrower().equals("Lina")).findFirst().orElseThrow();
        reopenedLoans.returnLoan(lina.id(), today.plusDays(1));
        assertEquals(1, reopenedBooks.findAll().get(0).availableCopies());
        Loan returned = loans.findAll().stream().filter(loan -> loan.id() == lina.id()).findFirst().orElseThrow();
        assertEquals(today.plusDays(1), returned.returnedOn());
        assertEquals("Returned", returned.status(today.plusDays(20)));
        assertThrows(SQLException.class, () -> reopenedLoans.returnLoan(lina.id(), today.plusDays(2)));
        assertEquals(1, books.findAll().get(0).availableCopies());
        loans.borrow(bookId, "New borrower", today.plusDays(1), today.plusDays(10));
        assertEquals(3, loans.findAll().size());
        assertEquals(2, books.findAll().get(0).activeLoans());
    }

    @Test
    void stockCannotBeReducedBelowLoansAndHistorySurvivesBookDeletion() throws SQLException {
        long id = addBook(2);
        loans.borrow(id, "Student", today, today.plusDays(3));
        assertThrows(SQLException.class, () -> books.update(new Book(id, "Renamed", "School", 0)));
        assertEquals(2, books.findAll().get(0).copies());
        books.update(new Book(id, "Renamed", "School", 1));
        assertEquals(0, books.findAll().get(0).availableCopies());
        assertThrows(SQLException.class, () -> books.delete(id));
        assertEquals(1, books.findAll().size());

        long loanId = loans.findAll().get(0).id();
        loans.returnLoan(loanId, today);
        books.delete(id);
        assertTrue(books.findAll().isEmpty());
        Loan history = loans.findAll().get(0);
        assertNull(history.bookId());
        assertEquals("Java Basics", history.bookTitle());
        assertEquals(today, history.returnedOn());
    }

    @Test
    void overdueCheckExcludesDueTodayAndReturnedLoans() throws SQLException {
        long id = addBook(3);
        loans.borrow(id, "Overdue", today.minusDays(7), today.minusDays(1));
        loans.borrow(id, "Due today", today.minusDays(7), today);
        loans.borrow(id, "Future", today, today.plusDays(1));
        List<Loan> history = loans.findAll();
        assertEquals("Overdue", history.get(0).status(today));
        assertEquals("Due today", history.get(1).status(today));
        assertEquals("On loan", history.get(2).status(today));
        assertEquals(1, loans.countOverdue(today));
        assertEquals(2, loans.countOverdue(today.plusDays(1)));
        loans.returnLoan(history.get(0).id(), today);
        assertEquals(0, loans.countOverdue(today));
    }

    @Test
    void validationRejectsInvalidLoansAndReturns() throws SQLException {
        long id = addBook(0);
        assertThrows(SQLException.class, () -> loans.borrow(id, "Student", today, today));
        assertThrows(SQLException.class, () -> loans.borrow(999, "Student", today, today));
        assertThrows(IllegalArgumentException.class, () -> loans.borrow(id, " ", today, today));
        assertThrows(IllegalArgumentException.class, () -> loans.borrow(id, "Student", today, null));
        assertThrows(IllegalArgumentException.class, () -> loans.borrow(id, "Student", today, today.minusDays(1)));
        assertTrue(loans.findAll().isEmpty());
        books.update(new Book(id, "Java Basics", "School", 1));
        loans.borrow(id, "Student", today, today);
        long loanId = loans.findAll().get(0).id();
        assertThrows(SQLException.class, () -> loans.returnLoan(loanId, today.minusDays(1)));
        assertThrows(SQLException.class, () -> loans.returnLoan(999, today));
        assertTrue(loans.findAll().get(0).isActive());
    }

    @Test
    void concurrentBorrowersCannotTakeTheSameLastCopy() throws Exception {
        long id = addBook(1);
        var executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> attemptBorrow(id, "First", start));
            var second = executor.submit(() -> attemptBorrow(id, "Second", start));
            start.countDown();
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertEquals(1, loans.findAll().size());
            assertEquals(0, books.findAll().get(0).availableCopies());
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean attemptBorrow(long id, String borrower, CountDownLatch start) throws Exception {
        start.await();
        try {
            loans.borrow(id, borrower, today, today);
            return true;
        } catch (SQLException exception) {
            assertTrue(exception.getMessage().contains("no available copies"), exception.getMessage());
            return false;
        }
    }

    @Test
    void phaseOneDatabaseIsUpgradedWithoutLosingBooks() throws SQLException {
        Path legacyFile = directory.resolve("legacy.db");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + legacyFile);
             var statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE books (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, author TEXT NOT NULL, copies INTEGER NOT NULL)");
            statement.executeUpdate("INSERT INTO books (title, author, copies) VALUES ('Existing book', 'Existing author', 2)");
        }
        BookDAO legacyBooks = new BookDAO(legacyFile);
        legacyBooks.initialize();
        Book existing = legacyBooks.findAll().get(0);
        assertEquals("Existing book", existing.title());
        assertEquals(2, existing.availableCopies());
        new LoanDAO(legacyFile).borrow(existing.id(), "Student", today, today.plusDays(1));
        assertEquals(1, legacyBooks.findAll().get(0).availableCopies());
    }
}
