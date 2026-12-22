package school.jombola.model;

public record Book(long id, String title, String author, int copies, int activeLoans) {
    public Book(long id, String title, String author, int copies) {
        this(id, title, author, copies, 0);
    }

    public Book {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Enter a book title.");
        }
        if (author == null || author.isBlank()) {
            throw new IllegalArgumentException("Enter an author.");
        }
        if (copies < 0) {
            throw new IllegalArgumentException("The number of copies cannot be negative.");
        }
        if (activeLoans < 0 || activeLoans > copies) {
            throw new IllegalArgumentException("Stock must cover all active loans.");
        }
        title = title.strip();
        author = author.strip();
    }

    public boolean isAvailable() {
        return availableCopies() > 0;
    }

    public int availableCopies() {
        return copies - activeLoans;
    }
}
