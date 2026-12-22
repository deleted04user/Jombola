package school.jombola;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import school.jombola.data.BookDAO;
import school.jombola.data.LoanDAO;
import school.jombola.model.Book;
import school.jombola.model.Loan;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class LibraryApp extends Application {
    private final BookDAO bookDAO = new BookDAO(Path.of("library.db"));
    private final LoanDAO loanDAO = new LoanDAO(Path.of("library.db"));
    private final ScheduledExecutorService databaseWorker = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "library-database");
        thread.setDaemon(true);
        return thread;
    });

    private final TableView<Book> table = new TableView<>();
    private final TextField titleInput = new TextField();
    private final TextField authorInput = new TextField();
    private final TextField copiesInput = new TextField();
    private final Button addButton = new Button("Add book");
    private final Button updateButton = new Button("Update");
    private final Button deleteButton = new Button("Delete");
    private final Button refreshButton = new Button("Refresh");
    private final Label status = new Label();
    private final Label overdueSummary = new Label("Checking due dates...");
    private final Label formHeading = new Label("New book");
    private VBox form;

    private final TableView<Loan> loanTable = new TableView<>();
    private final ComboBox<Book> bookPicker = new ComboBox<>();
    private final TextField borrowerInput = new TextField();
    private final DatePicker dueDateInput = new DatePicker(LocalDate.now().plusDays(14));
    private final Button borrowButton = new Button("Record loan");
    private final Button returnButton = new Button("Record return");
    private VBox loansPanel;

    @Override
    public void start(Stage stage) {
        Label heading = new Label("School Library");
        heading.getStyleClass().add("heading");
        Label subtitle = new Label("Manage your catalogue, loans and returns.");
        subtitle.getStyleClass().add("muted");
        VBox headingBlock = new VBox(4, heading, subtitle);
        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        refreshButton.setOnAction(event -> refreshCatalogue());
        HBox header = new HBox(16, headingBlock, headerSpacer, overdueSummary, refreshButton);
        header.setAlignment(Pos.CENTER_LEFT);

        configureTable();
        VBox catalogue = createCatalogue();
        form = createForm();

        HBox content = new HBox(20, catalogue, form);
        HBox.setHgrow(catalogue, Priority.ALWAYS);
        loansPanel = createLoansPanel();
        TabPane tabs = new TabPane(new Tab("Books", content), new Tab("Loans & Returns", loansPanel));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        status.setWrapText(true);

        VBox root = new VBox(20, header, tabs, status);
        root.setPadding(new Insets(24));
        Scene scene = new Scene(root, 1100, 680);
        scene.getStylesheets().add(getClass().getResource("/library.css").toExternalForm());
        stage.setTitle("Jombola Library Management");
        stage.setMinWidth(980);
        stage.setMinHeight(580);
        stage.setScene(scene);
        stage.show();

        refreshCatalogue();
        databaseWorker.scheduleWithFixedDelay(this::checkDueDates, 10, 10, TimeUnit.SECONDS);
    }

    private void configureTable() {
        TableColumn<Book, String> title = new TableColumn<>("Title");
        title.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().title()));
        title.setMinWidth(140);

        TableColumn<Book, String> author = new TableColumn<>("Author");
        author.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().author()));
        author.setMinWidth(120);

        TableColumn<Book, Integer> copies = new TableColumn<>("Total");
        copies.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(row.getValue().copies()));
        copies.setMinWidth(65);
        copies.setMaxWidth(90);

        TableColumn<Book, Integer> available = new TableColumn<>("Available");
        available.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(row.getValue().availableCopies()));
        available.setMinWidth(80);
        available.setMaxWidth(100);

        TableColumn<Book, String> availability = new TableColumn<>("Availability");
        availability.setCellValueFactory(row -> new ReadOnlyStringWrapper(
                row.getValue().isAvailable() ? "Available" : "Unavailable"));
        availability.setMinWidth(100);
        availability.setMaxWidth(130);

        table.getColumns().add(title);
        table.getColumns().add(author);
        table.getColumns().add(copies);
        table.getColumns().add(available);
        table.getColumns().add(availability);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("No books in the catalogue."));
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) -> {
            if (selected == null) {
                resetFields();
            } else {
                formHeading.setText("Edit book");
                titleInput.setText(selected.title());
                authorInput.setText(selected.author());
                copiesInput.setText(Integer.toString(selected.copies()));
            }
        });
        addButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNotNull());
        updateButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        deleteButton.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
    }

    private VBox createCatalogue() {
        Label heading = new Label("Book catalogue");
        heading.getStyleClass().add("section-heading");
        VBox catalogue = new VBox(12, heading, table);
        catalogue.getStyleClass().add("panel");
        VBox.setVgrow(table, Priority.ALWAYS);
        return catalogue;
    }

    private VBox createForm() {
        formHeading.getStyleClass().add("section-heading");
        titleInput.setPromptText("e.g. The Little Prince");
        authorInput.setPromptText("e.g. Antoine de Saint-Exupery");
        copiesInput.setPromptText("e.g. 3");

        addButton.getStyleClass().add("primary-button");
        addButton.setMaxWidth(Double.MAX_VALUE);
        addButton.setOnAction(event -> saveBook(false));
        updateButton.setOnAction(event -> saveBook(true));
        deleteButton.getStyleClass().add("delete-button");
        deleteButton.setOnAction(event -> deleteSelectedBook());
        Button clearButton = new Button("New / Clear");
        clearButton.setOnAction(event -> clearForm());
        HBox editActions = new HBox(8, updateButton, deleteButton, clearButton);

        VBox bookForm = new VBox(12, formHeading,
                field("Title", titleInput), field("Author", authorInput),
                field("Total copies", copiesInput), addButton, editActions);
        bookForm.getStyleClass().add("panel");
        bookForm.setPrefWidth(300);
        bookForm.setMinWidth(300);
        return bookForm;
    }

    private VBox field(String text, Control input) {
        Label label = new Label(text);
        label.setLabelFor(input);
        return new VBox(6, label, input);
    }

    private VBox createLoansPanel() {
        Label heading = new Label("Record a new loan");
        heading.getStyleClass().add("section-heading");

        bookPicker.setPromptText("Select an available book");
        bookPicker.setMaxWidth(Double.MAX_VALUE);
        bookPicker.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(Book book) {
                return book == null ? "" : book.title() + " — " + book.author()
                        + " (" + book.availableCopies() + " available)";
            }

            @Override
            public Book fromString(String text) {
                return null; // The book picker is not editable.
            }
        });
        borrowerInput.setPromptText("Student or staff name");
        borrowerInput.setMaxWidth(Double.MAX_VALUE);
        dueDateInput.setEditable(false);
        dueDateInput.setMaxWidth(Double.MAX_VALUE);
        borrowButton.getStyleClass().add("primary-button");
        borrowButton.disableProperty().bind(bookPicker.valueProperty().isNull());
        borrowButton.setOnAction(event -> recordLoan());

        VBox bookField = field("Book", bookPicker);
        bookField.setMinWidth(220);
        VBox borrowerField = field("Borrower", borrowerInput);
        HBox.setHgrow(bookField, Priority.ALWAYS);
        HBox.setHgrow(borrowerField, Priority.ALWAYS);
        HBox loanFields = new HBox(12, bookField, borrowerField,
                field("Due date", dueDateInput), borrowButton);
        loanFields.setAlignment(Pos.BOTTOM_LEFT);

        Label historyHeading = new Label("Loan history");
        historyHeading.getStyleClass().add("section-heading");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        returnButton.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Loan selected = loanTable.getSelectionModel().getSelectedItem();
            return selected == null || !selected.isActive();
        }, loanTable.getSelectionModel().selectedItemProperty()));
        returnButton.setOnAction(event -> recordReturn());
        HBox historyToolbar = new HBox(12, historyHeading, spacer, returnButton);
        historyToolbar.setAlignment(Pos.CENTER_LEFT);

        configureLoanTable();
        VBox.setVgrow(loanTable, Priority.ALWAYS);
        VBox panel = new VBox(14, heading, loanFields, new Separator(), historyToolbar, loanTable);
        panel.getStyleClass().add("panel");
        return panel;
    }

    private void configureLoanTable() {
        TableColumn<Loan, String> book = new TableColumn<>("Book");
        book.setCellValueFactory(row -> new ReadOnlyStringWrapper(
                row.getValue().bookTitle() + " — " + row.getValue().bookAuthor()));
        book.setMinWidth(160);
        TableColumn<Loan, String> borrower = new TableColumn<>("Borrower");
        borrower.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().borrower()));
        borrower.setMinWidth(120);
        TableColumn<Loan, LocalDate> borrowed = new TableColumn<>("Loan date");
        borrowed.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(row.getValue().borrowedOn()));
        borrowed.setMinWidth(100);
        TableColumn<Loan, LocalDate> due = new TableColumn<>("Due date");
        due.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(row.getValue().dueOn()));
        due.setMinWidth(100);
        TableColumn<Loan, LocalDate> returned = new TableColumn<>("Returned");
        returned.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(row.getValue().returnedOn()));
        returned.setMinWidth(100);
        TableColumn<Loan, String> state = new TableColumn<>("Status");
        state.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().status(LocalDate.now())));
        state.setMinWidth(100);
        loanTable.getColumns().addAll(List.of(book, borrower, borrowed, due, returned, state));
        loanTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        loanTable.setPlaceholder(new Label("No loans recorded yet."));
    }

    private void recordLoan() {
        Book selected = bookPicker.getValue();
        String borrower = borrowerInput.getText();
        LocalDate today = LocalDate.now();
        LocalDate dueDate = dueDateInput.getValue();
        if (selected == null) {
            showStatus("Choose an available book.", true);
            return;
        }
        if (borrower.isBlank()) {
            showStatus("Enter the borrower's name.", true);
            return;
        }
        if (dueDate == null || dueDate.isBefore(today)) {
            showStatus("Choose a due date on or after today.", true);
            return;
        }
        runDatabaseTask(() -> loanDAO.borrow(selected.id(), borrower, today, dueDate), "Loan recorded.");
    }

    private void recordReturn() {
        Loan selected = loanTable.getSelectionModel().getSelectedItem();
        if (selected != null && selected.isActive()) {
            LocalDate today = LocalDate.now();
            runDatabaseTask(() -> loanDAO.returnLoan(selected.id(), today), "Return recorded.");
        }
    }

    private void clearForm() {
        table.getSelectionModel().clearSelection();
        resetFields();
    }

    private void resetFields() {
        formHeading.setText("New book");
        titleInput.clear();
        authorInput.clear();
        copiesInput.clear();
    }

    private void saveBook(boolean editing) {
        Book selected = table.getSelectionModel().getSelectedItem();
        long id = editing ? selected.id() : 0;
        Book book;
        try {
            int copies = Integer.parseInt(copiesInput.getText().strip());
            book = new Book(id, titleInput.getText(), authorInput.getText(), copies);
        } catch (NumberFormatException exception) {
            showStatus("Enter a whole number for copies (0 or more).", true);
            return;
        } catch (IllegalArgumentException exception) {
            showStatus(exception.getMessage(), true);
            return;
        }

        runDatabaseTask(() -> {
            if (editing) {
                bookDAO.update(book);
            } else {
                bookDAO.insert(book);
            }
        }, editing ? "Book updated." : "Book added.");
    }

    private void deleteSelectedBook() {
        Book selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete \"" + selected.title() + "\" from the catalogue?",
                ButtonType.CANCEL, ButtonType.OK);
        confirmation.initOwner(table.getScene().getWindow());
        confirmation.setHeaderText("Delete book");
        if (confirmation.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
            runDatabaseTask(() -> bookDAO.delete(selected.id()), "Book deleted.");
        }
    }

    private void refreshCatalogue() {
        runDatabaseTask(bookDAO::initialize, "Library loaded.");
    }

    @FunctionalInterface
    private interface DatabaseAction {
        void run() throws SQLException;
    }

    private record LibraryData(List<Book> books, List<Loan> loans) {}

    private void runDatabaseTask(DatabaseAction operation, String successMessage) {
        setBusy(true);
        showStatus("Working...", false);
        Task<LibraryData> task = new Task<>() {
            @Override
            protected LibraryData call() throws SQLException {
                // SQLite work runs on the database worker thread.
                operation.run();
                return new LibraryData(bookDAO.findAll(), loanDAO.findAll());
            }
        };
        // JavaFX invokes these handlers on the JavaFX Application Thread.
        task.setOnSucceeded(event -> {
            LibraryData data = task.getValue();
            table.getItems().setAll(data.books());
            clearForm();
            loanTable.getSelectionModel().clearSelection();
            loanTable.getItems().setAll(data.loans());
            bookPicker.setValue(null);
            bookPicker.getSelectionModel().clearSelection();
            bookPicker.getItems().setAll(data.books().stream().filter(Book::isAvailable).toList());
            borrowerInput.clear();
            dueDateInput.setValue(LocalDate.now().plusDays(14));
            updateOverdueSummary((int) data.loans().stream()
                    .filter(loan -> loan.isOverdue(LocalDate.now())).count());
            showStatus(successMessage + " " + table.getItems().size() + " book(s) in the catalogue.", false);
            setBusy(false);
        });
        task.setOnFailed(event -> {
            showStatus("Database error. " + task.getException().getMessage(), true);
            setBusy(false);
        });
        databaseWorker.execute(task);
    }

    private void checkDueDates() {
        try {
            int overdue = loanDAO.countOverdue(LocalDate.now());
            // The scheduler runs outside JavaFX. Deliver its result on the UI thread.
            Platform.runLater(() -> {
                updateOverdueSummary(overdue);
                loanTable.refresh();
            });
        } catch (SQLException exception) {
            Platform.runLater(() -> {
                overdueSummary.setText("Due-date check failed");
                overdueSummary.getStyleClass().setAll("label", "error");
            });
        }
    }

    private void updateOverdueSummary(int overdue) {
        overdueSummary.setText(overdue + " overdue loan" + (overdue == 1 ? "" : "s"));
        overdueSummary.getStyleClass().setAll("label", overdue > 0 ? "error" : "muted");
    }

    private void setBusy(boolean busy) {
        table.setDisable(busy);
        form.setDisable(busy);
        loansPanel.setDisable(busy);
        refreshButton.setDisable(busy);
    }

    private void showStatus(String message, boolean error) {
        status.setText(message);
        status.getStyleClass().setAll("label", error ? "error" : "muted");
    }

    @Override
    public void stop() {
        databaseWorker.shutdownNow();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
