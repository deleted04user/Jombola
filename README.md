# Jombola — School Library Management

A small desktop application for a Java coursework project. It uses Java 17, JavaFX, Maven, SQLite and Java threads.

## Project phases

| Phase | Scope | Deliverables |
| --- | --- | --- |
| 1 — Book catalogue (implemented) | Add, display, edit and delete books. Show availability based on stock. Validate input and save records in SQLite using a background thread. | JavaFX catalogue, book model, database access class, Maven configuration, automated tests and this README. |
| 2 — Loans, returns and due dates (implemented) | Record loans and returns, calculate available stock, protect active loans and check overdue loans every 10 seconds in the background. | Loan model, database table and operations, loan/return interface, scheduled due-date checker and tests. |

## Requirements

- JDK 17
- Apache Maven 3.9 or a compatible version
- A desktop environment for the JavaFX window
- Internet access on the first build so Maven can retrieve dependencies

## Run the application

Open a terminal in the Jombola project directory and run:

```sh
mvn javafx:run
```

Maven compiles the application and launches its JavaFX window. On the first launch, the application creates `library.db` in the project directory automatically. Books and loan history are saved locally and restored when the application reopens. Existing Phase 1 databases are upgraded automatically by creating the loans table alongside the existing books.

## Using Phase 1

1. Open **Books** and enter a title, author and total number of copies in the **New book** form.
2. Click **Add book**. The book appears in the catalogue.
3. Select a book to edit its details, then click **Update**.
4. Click **Delete** on a selected book and confirm to remove it.
5. Click **New / Clear** to enter a different book. Use **Refresh** to reload the catalogue from disk.

The catalogue displays total copies and available copies. Available copies equal total copies minus active loans. Stock reductions must cover all active loans, and a book can be deleted after every borrowed copy has been returned.

## Using Phase 2

1. Open **Loans & Returns**.
2. Select an available book, enter the borrower's name and select a due date. The default due date is 14 days from today.
3. Click **Record loan**. The new entry appears in the loan history, and the book's available copies decrease.
4. Select an active loan in the history and click **Record return**. Its return date is recorded, and the available stock increases.
5. Review the loan status and the overdue count in the header. The application checks due dates automatically every 10 seconds.

An active loan has the status **On loan**, **Due today** or **Overdue**. A loan becomes overdue after its due date has passed. A completed loan has the status **Returned**, and its history remains available even if the book is later deleted from the catalogue.

## Project structure

```text
Jombola/
├── pom.xml
├── README.md
├── library.db                     (created when the app runs)
└── src/
    ├── main/
    │   ├── java/school/jombola/
    │   │   ├── LibraryApp.java    JavaFX interface and background tasks
    │   │   ├── model/
    │   │   │   ├── Book.java      Book data, validation and available copies
    │   │   │   └── Loan.java      Loan dates and status
    │   │   └── data/
    │   │       ├── Database.java SQLite connection and table creation
    │   │       ├── BookDAO.java  Book database operations
    │   │       └── LoanDAO.java  Loan, return and overdue queries
    │   └── resources/
    │       └── library.css        Interface styling
    └── test/java/school/jombola/data/
        ├── BookDAOTest.java       Book and persistence tests
        └── LoanDAOTest.java       Loan, return, stock and overdue tests
```

The `books` table stores four columns in SQLite.

| Column | Purpose |
| --- | --- |
| id | Automatically generated unique identifier |
| title | Book title |
| author | Author name |
| copies | Total number of physical copies, zero or greater |

The `loans` table records the loan history.

| Column | Purpose |
| --- | --- |
| id | Unique loan identifier |
| book_id | References the book in the catalogue |
| book_title, book_author | Book details recorded when the loan is created |
| borrower | Name of the borrower |
| borrowed_on | Loan date |
| due_on | Date the book should be returned |
| returned_on | Return date, empty while the loan is active |

`BookDAO` and `LoanDAO` use JDBC prepared statements. Each operation closes its connection, statement and result set automatically. SQLite checks the available stock when inserting a loan, and returning a loan updates its return date only once. Book details stored in loan history allow old records to remain readable after a book is deleted.

## How threads are used

JavaFX has a special **JavaFX Application Thread** that processes user events and manages the interface. Reading and writing SQLite can take time, so the application performs these operations on a separate thread.

1. A button action on the JavaFX Application Thread creates a JavaFX `Task<LibraryData>`.
2. A single-thread `ScheduledExecutorService` runs the task's `call()` method on the background thread named `library-database`.
3. The task reads or writes the database and returns the updated lists of books and loans.
4. JavaFX runs the task's `setOnSucceeded` or `setOnFailed` handlers on the JavaFX Application Thread. These handlers update the table, status message and controls safely.

The form and catalogue controls are temporarily disabled while a database task is pending. This prevents overlapping edits while JavaFX can continue rendering the window and processing other events.

For Phase 2, the same executor uses `scheduleWithFixedDelay` to run `checkDueDates()` every 10 seconds. The method queries SQLite for active loans with a due date before today. It uses `Platform.runLater()` to update the header's overdue count and refresh the loan statuses on the JavaFX Application Thread. Sharing one worker keeps database actions and periodic checks in order. The executor is shut down when the application closes.

## Testing

Run all automated tests:

```sh
mvn test
```

The tests cover book management, persistence, stock calculations, invalid input, loan and return rules, overdue status, concurrent attempts to borrow the last copy, history retention and Phase 1 database compatibility. They use temporary SQLite files.

To test the JavaFX interface manually:

| Action | Expected result |
| --- | --- |
| Add a valid book with 2 copies | The book appears as Available. |
| Edit its copies to 0 | The book becomes Unavailable. |
| Enter a blank title, negative stock or nonnumeric stock | A validation message appears and the edit is rejected. |
| Close and reopen the application | Saved records are restored. |
| Attempt to delete a book and cancel | The book remains. |
| Confirm deletion | The book disappears. |
| Record a loan for a book with 1 available copy | The loan appears in history and the book becomes Unavailable. |
| Try reducing stock below the active loan count or deleting the borrowed book | The application displays an error and preserves the data. |
| Enter a blank borrower or a due date before today | The loan is rejected. |
| Record the return of an active loan | Availability increases and the loan status becomes Returned. |
| Select the returned loan | The return button is disabled. |
| Reopen the application | Books, active loans and completed loan history are restored. |
