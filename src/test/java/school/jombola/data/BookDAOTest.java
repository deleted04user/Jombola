package school.jombola.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import school.jombola.model.Book;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BookDAOTest {
    @TempDir
    Path tempDirectory;

    @Test
    void booksCanBeAddedEditedDeletedAndReadAfterReopeningDatabase() throws SQLException {
        Path database = tempDirectory.resolve("test-library.db");
        BookDAO dao = new BookDAO(database);
        dao.initialize();
        assertTrue(dao.findAll().isEmpty());

        dao.insert(new Book(0, "The Little Prince", "Antoine de Saint-Exupery", 3));
        dao.insert(new Book(0, "1984", "George Orwell", 0));

        BookDAO reopened = new BookDAO(database);
        reopened.initialize();
        List<Book> books = reopened.findAll();
        assertEquals(2, books.size());
        assertEquals("1984", books.get(0).title());
        assertFalse(books.get(0).isAvailable());
        Book book = books.get(1);
        assertTrue(book.isAvailable());
        assertEquals(3, book.copies());

        reopened.update(new Book(book.id(), "Le Petit Prince", book.author(), 0));
        Book updated = reopened.findAll().get(1);
        assertEquals("Le Petit Prince", updated.title());
        assertEquals(book.id(), updated.id());
        assertFalse(updated.isAvailable());

        reopened.delete(updated.id());
        assertEquals(1, reopened.findAll().size());
        assertEquals("1984", reopened.findAll().get(0).title());
    }

    @Test
    void invalidBookDetailsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Book(0, " ", "Author", 1));
        assertThrows(IllegalArgumentException.class, () -> new Book(0, "Title", "", 1));
        assertThrows(IllegalArgumentException.class, () -> new Book(0, "Title", "Author", -1));
        Book book = new Book(0, " Title ", " Author ", 0);
        assertEquals("Title", book.title());
        assertEquals("Author", book.author());
        assertFalse(book.isAvailable());
    }

    @Test
    void changingUnknownBooksReportsAnError() throws SQLException {
        BookDAO dao = new BookDAO(tempDirectory.resolve("test-library.db"));
        dao.initialize();
        assertThrows(SQLException.class, () -> dao.update(new Book(42, "Title", "Author", 1)));
        assertThrows(SQLException.class, () -> dao.delete(42));
        assertTrue(dao.findAll().isEmpty());
    }
}
