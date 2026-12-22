package school.jombola.model;

import java.time.LocalDate;

public record Loan(long id, Long bookId, String bookTitle, String bookAuthor,
                   String borrower, LocalDate borrowedOn, LocalDate dueOn, LocalDate returnedOn) {
    public boolean isActive() {
        return returnedOn == null;
    }

    public boolean isOverdue(LocalDate today) {
        return isActive() && dueOn.isBefore(today);
    }

    public String status(LocalDate today) {
        if (!isActive()) {
            return "Returned";
        }
        if (isOverdue(today)) {
            return "Overdue";
        }
        if (dueOn.equals(today)) {
            return "Due today";
        }
        return "On loan";
    }
}
