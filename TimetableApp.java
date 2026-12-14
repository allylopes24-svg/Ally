import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public class TimetableApp extends Application {

    // =====================================================
    // CSS (embedded, so this is the only frontend file)
    // =====================================================
    private static final String CSS = """
            .root { -fx-font-size: 14px; -fx-base: #f4f4f4; }

            .top { -fx-padding: 14 16 10 16; -fx-border-color: transparent transparent #c8c8c8 transparent; }
            .title { -fx-font-size: 20px; -fx-font-weight: bold; }
            .subtitle { -fx-text-fill: #666666; }

            .menu { -fx-padding: 12; -fx-min-width: 200; -fx-background-color: #eeeeee; }
            .menu .button { -fx-alignment: CENTER_LEFT; -fx-padding: 8 12; }
            .menu .button.active { -fx-background-color: #1f5fbf; -fx-text-fill: white; }

            .content { -fx-padding: 16; -fx-alignment: TOP_LEFT; }
            .heading { -fx-font-size: 16px; -fx-font-weight: bold; }

            .ok   { -fx-background-color: #d9f2dd; -fx-padding: 6 10; -fx-background-radius: 4; }
            .warn { -fx-background-color: #fff1c2; -fx-padding: 6 10; -fx-background-radius: 4; }
            .err  { -fx-background-color: #f8d7d4; -fx-padding: 6 10; -fx-background-radius: 4; }

            .grid { -fx-hgap: 2; -fx-vgap: 2; }
            .header-cell {
                -fx-background-color: #e4e4e4; -fx-font-weight: bold;
                -fx-alignment: CENTER; -fx-padding: 6; -fx-min-width: 50;
            }
            .cell {
                -fx-alignment: CENTER; -fx-text-alignment: CENTER;
                -fx-padding: 6; -fx-min-width: 95; -fx-min-height: 46;
                -fx-border-color: #c8c8c8;
            }
            .cell-lab   { -fx-background-color: #fde6c3; }
            .cell-lec   { -fx-background-color: #d8e8fb; }
            .cell-empty { -fx-text-fill: #999999; }

            .popup { -fx-padding: 16; }
            """;

    // =====================================================
    // Bridge to the C backend (runs ./timetable and parses its text)
    // =====================================================
    static class BackendClient {
        static final int DAYS = 5;
        static final int PERIODS = 6;

        private static final String PROMPT = "Enter your choice: ";
        private static final String MENU_START = "\n1. Add Subject";

        static class GenResult {
            boolean ok;
            String message = "";
            List<String> warnings = new ArrayList<>();
        }

        private final File exe;
        private final List<String> log = new ArrayList<>(); // successful commands, replayed on each run
        private boolean generated = false;

        BackendClient() {
            boolean win = System.getProperty("os.name").toLowerCase().contains("win");
            exe = new File(win ? "timetable.exe" : "timetable").getAbsoluteFile();
        }

        boolean isAvailable() {
            return exe.exists();
        }

        boolean isGenerated() {
            return generated;
        }

        void reset() {
            log.clear();
            generated = false;
        }

        // Menu 1
        String addSubject(int section, String name, String teacher, boolean lab, int perWeek) throws IOException {
            String cmd = "1\n" + section + "\n" + name + "\n" + teacher + "\n"
                    + (lab ? 2 : 1) + "\n" + perWeek + "\n";
            String msg = message(execute(cmd));
            if (msg.equals("Subject added."))
                log.add(cmd);
            return msg;
        }

        // Menu 2: rows of {section, name, teacher, type, perWeek}
        List<String[]> listSubjects() throws IOException {
            List<String[]> rows = new ArrayList<>();
            for (String line : execute("2\n").split("\n")) {
                String t = line.trim();
                if (t.isEmpty() || t.startsWith("Section") || t.startsWith("No subjects"))
                    continue;
                String[] parts = t.split("\\s+");
                if (parts.length == 5)
                    rows.add(parts);
            }
            return rows;
        }

        // Menu 3
        String deleteSubject(int section, String name) throws IOException {
            String cmd = "3\n" + section + "\n" + name + "\n";
            String msg = message(execute(cmd));
            if (msg.equals("Subject deleted."))
                log.add(cmd);
            return msg;
        }

        // Menu 4
        GenResult generate() throws IOException {
            String seg = execute("4\n");
            GenResult g = new GenResult();
            if (seg.contains("Timetable generated.")) {
                g.ok = true;
                g.message = "Timetable generated.";
                log.add("4\n");
                generated = true;
                for (String line : seg.split("\n"))
                    if (line.startsWith("Warning:"))
                        g.warnings.add(line.trim());
            } else {
                g.message = seg.trim();
            }
            return g;
        }

        // Menu 5: [day][period] = {subject, teacher}, empty strings for free slots
        String[][][] timetable(int section) throws IOException {
            String[] lines = execute("5\n" + section + "\n").split("\n", -1);
            int i = 0;
            while (i < lines.length && !lines[i].contains("TIMETABLE - SECTION"))
                i++;
            i += 2; // skip title line and period header line
            String[][][] t = new String[DAYS][PERIODS][2];
            for (int d = 0; d < DAYS; d++) {
                String subj = i < lines.length ? lines[i] : "";
                String teach = i + 1 < lines.length ? lines[i + 1] : "";
                for (int p = 0; p < PERIODS; p++) {
                    t[d][p][0] = cell(subj, p);
                    t[d][p][1] = cell(teach, p);
                }
                i += 3; // subjects, teachers, blank line
            }
            return t;
        }

        // C prints 6 characters for the day name, then 12 per period
        private static String cell(String line, int p) {
            int s = 6 + 12 * p;
            if (line.length() <= s)
                return "";
            String c = line.substring(s, Math.min(line.length(), s + 12)).trim();
            return c.equals("-----") ? "" : c;
        }

        private static String message(String seg) {
            String s = seg.trim();
            int i = s.lastIndexOf(": ");
            return i >= 0 ? s.substring(i + 2).trim() : s;
        }

        // The C program keeps data in memory, so each call replays the logged
        // commands, runs the new one, then sends 6 (Exit). Only the output of
        // the new command is returned.
        private String execute(String action) throws IOException {
            StringBuilder in = new StringBuilder();
            for (String c : log)
                in.append(c);
            in.append(action).append("6\n");

            Process proc = new ProcessBuilder(exe.getPath()).redirectErrorStream(true).start();
            try (OutputStream os = proc.getOutputStream()) {
                os.write(in.toString().getBytes(StandardCharsets.UTF_8));
            }
            String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
            try {
                proc.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            String[] parts = out.split(Pattern.quote(PROMPT), -1);
            int n = log.size() + 1;
            if (parts.length <= n)
                throw new IOException("Unexpected output from the backend.");
            String seg = parts[n];
            int cut = seg.indexOf(MENU_START);
            return cut >= 0 ? seg.substring(0, cut) : seg;
        }
    }

    // =====================================================
    // JavaFX frontend
    // =====================================================
    private final BackendClient backend = new BackendClient();
    private final StackPane content = new StackPane();
    private final List<Button> menuButtons = new ArrayList<>();
    private Stage stage;
    private static final String[] DAY_NAMES = { "Mon", "Tue", "Wed", "Thu", "Fri" };

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        this.stage = stage;

        Label title = new Label("Classroom Timetable Generator");
        title.getStyleClass().add("title");
        Label sub = new Label("Labs are placed first, then lectures. A circular list of days rotates the start day.");
        sub.getStyleClass().add("subtitle");
        VBox top = new VBox(2, title, sub);
        top.getStyleClass().add("top");

        String[] items = { "Add Subject", "Display Subjects", "Delete Subject",
                "Generate Timetable", "Display Timetable", "Exit" };
        VBox menu = new VBox(6);
        menu.getStyleClass().add("menu");
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            Button b = new Button((i + 1) + ". " + items[i]);
            b.setMaxWidth(Double.MAX_VALUE);
            b.setOnAction(e -> select(idx));
            menuButtons.add(b);
            menu.getChildren().add(b);
        }

        content.getStyleClass().add("content");
        BorderPane root = new BorderPane();
        root.setTop(top);
        root.setLeft(menu);
        root.setCenter(content);

        Scene scene = new Scene(root, 1000, 640);
        scene.getStylesheets().add("data:text/css;base64,"
                + Base64.getEncoder().encodeToString(CSS.getBytes(StandardCharsets.UTF_8)));

        stage.setTitle("Classroom Timetable Generator");
        stage.setScene(scene);
        stage.show();
        select(0);
    }

    private void select(int i) {
        for (Button b : menuButtons)
            b.getStyleClass().remove("active");
        menuButtons.get(i).getStyleClass().add("active");

        if (i == 5) {
            Platform.exit();
            return;
        } // 6. Exit

        if (!backend.isAvailable()) {
            content.getChildren().setAll(panel("Backend not found",
                    msgLabel("Compile backend.c first: gcc backend.c -o timetable "
                            + "(timetable.exe on Windows), and run the app from the same folder.", "err")));
            return;
        }
        Node n;
        switch (i) {
            case 0:
                n = addPanel();
                break;
            case 1:
                n = listPanel();
                break;
            case 2:
                n = deletePanel(null, true);
                break;
            case 3:
                n = generatePanel();
                break;
            default:
                n = timetablePanel();
        }
        content.getChildren().setAll(n);
    }

    // ---------- helpers ----------
    private static Node panel(String heading, Node... nodes) {
        Label h = new Label(heading);
        h.getStyleClass().add("heading");
        VBox box = new VBox(12, h);
        box.getChildren().addAll(nodes);
        return box;
    }

    private static Label msgLabel(String text, String cls) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.getStyleClass().add(cls);
        return l;
    }

    private static void setStatus(Label l, String text, boolean ok) {
        l.setText(text);
        l.setWrapText(true);
        l.getStyleClass().removeAll("ok", "err");
        l.getStyleClass().add(ok ? "ok" : "err");
    }

    private static String key(String sec, String name) { // C prints only 10 characters of a name
        return sec + "|" + (name.length() > 10 ? name.substring(0, 10) : name);
    }

    private Set<String> labSet() throws IOException {
        Set<String> labs = new HashSet<>();
        for (String[] r : backend.listSubjects())
            if (r[3].equals("Lab"))
                labs.add(key(r[0], r[1]));
        return labs;
    }

    // ---------- 1. Add Subject ----------
    private Node addPanel() {
        ChoiceBox<String> section = new ChoiceBox<>(
                FXCollections.observableArrayList("Section 1 (A)", "Section 2 (B)"));
        section.getSelectionModel().selectFirst();

        TextField name = new TextField();
        name.setPromptText("e.g. Maths");
        TextField teacher = new TextField();
        teacher.setPromptText("e.g. Sharma");

        ChoiceBox<String> type = new ChoiceBox<>(FXCollections.observableArrayList("Lecture", "Lab"));
        type.getSelectionModel().selectFirst();

        Spinner<Integer> perWeek = new Spinner<>(1, BackendClient.DAYS, 4);
        Label perLabel = new Label("Lectures per week");
        type.valueProperty().addListener((o, a, b) -> perLabel
                .setText("Lab".equals(b) ? "Lab blocks per week (2 periods each)" : "Lectures per week"));

        Label status = new Label();
        Button add = new Button("Add");
        Button sample = new Button("Load sample data");

        add.setOnAction(e -> {
            String n = name.getText().trim(), t = teacher.getText().trim();
            if (!n.matches("\\S{1,19}") || !t.matches("\\S{1,19}")) {
                setStatus(status, "Subject and teacher: 1 to 19 characters, no spaces.", false);
                return;
            }
            try {
                int sec = section.getSelectionModel().getSelectedIndex() + 1;
                String msg = backend.addSubject(sec, n, t, "Lab".equals(type.getValue()), perWeek.getValue());
                boolean ok = msg.equals("Subject added.");
                setStatus(status, msg, ok);
                if (ok) {
                    name.clear();
                    teacher.clear();
                }
            } catch (IOException ex) {
                setStatus(status, "Backend error: " + ex.getMessage(), false);
            }
        });

        sample.setOnAction(e -> {
            try {
                backend.reset();
                backend.addSubject(1, "Maths", "Sharma", false, 4);
                backend.addSubject(1, "DSLab", "Rao", true, 2);
                backend.addSubject(2, "Chem", "Sharma", false, 4);
                setStatus(status, "Sample data loaded (3 subjects).", true);
            } catch (IOException ex) {
                setStatus(status, "Backend error: " + ex.getMessage(), false);
            }
        });

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(10);
        form.addRow(0, new Label("Section"), section);
        form.addRow(1, new Label("Subject"), name);
        form.addRow(2, new Label("Teacher"), teacher);
        form.addRow(3, new Label("Type"), type);
        form.addRow(4, perLabel, perWeek);

        return panel("Add Subject", form, new HBox(8, add, sample), status);
    }

    // ---------- 2. Display Subjects ----------
    private Node listPanel() {
        TableView<String[]> table = new TableView<>();
        String[] heads = { "Section", "Subject", "Teacher", "Type", "Per week" };
        for (int i = 0; i < heads.length; i++) {
            final int col = i;
            TableColumn<String[], String> c = new TableColumn<>(heads[i]);
            c.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue()[col]));
            table.getColumns().add(c);
        }
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPlaceholder(new Label("No subjects added!"));
        try {
            table.setItems(FXCollections.observableArrayList(backend.listSubjects()));
        } catch (IOException ex) {
            return panel("Display Subjects", msgLabel("Backend error: " + ex.getMessage(), "err"));
        }
        return panel("Display Subjects", table);
    }

    // ---------- 3. Delete Subject ----------
    private Node deletePanel(String message, boolean ok) {
        List<String[]> rows;
        try {
            rows = backend.listSubjects();
        } catch (IOException ex) {
            return panel("Delete Subject", msgLabel("Backend error: " + ex.getMessage(), "err"));
        }

        ChoiceBox<String> choice = new ChoiceBox<>();
        for (String[] r : rows)
            choice.getItems().add(r[0] + " - " + r[1] + " (" + r[2] + ")");
        if (!rows.isEmpty())
            choice.getSelectionModel().selectFirst();

        Label status = new Label();
        if (message != null)
            setStatus(status, message, ok);

        Button del = new Button("Delete selected");
        del.setDisable(rows.isEmpty());
        del.setOnAction(e -> {
            int i = choice.getSelectionModel().getSelectedIndex();
            if (i < 0)
                return;
            String[] r = rows.get(i);
            try {
                String msg = backend.deleteSubject(r[0].equals("A") ? 1 : 2, r[1]);
                content.getChildren().setAll(deletePanel(msg, msg.equals("Subject deleted.")));
            } catch (IOException ex) {
                setStatus(status, "Backend error: " + ex.getMessage(), false);
            }
        });

        Label empty = new Label(rows.isEmpty() ? "No subjects added!" : "");
        return panel("Delete Subject", choice, del, empty, status);
    }

    // ---------- 4. Generate Timetable (opens the result popup) ----------
    private Node generatePanel() {
        Label info = new Label(
                "Labs are placed first, then lectures. A warning is shown for anything that cannot be fitted.");
        info.setWrapText(true);
        Button go = new Button("Generate Timetable");
        Label status = new Label();

        go.setOnAction(e -> {
            try {
                BackendClient.GenResult g = backend.generate();
                if (!g.ok) {
                    setStatus(status, g.message, false);
                    return;
                }
                setStatus(status, g.warnings.isEmpty()
                        ? "Timetable generated. The result window has opened."
                        : "Timetable generated with warnings. The result window has opened.",
                        g.warnings.isEmpty());
                openResultWindow(g);
            } catch (IOException ex) {
                setStatus(status, "Backend error: " + ex.getMessage(), false);
            }
        });
        return panel("Generate Timetable", info, go, status);
    }

    private void openResultWindow(BackendClient.GenResult g) throws IOException {
        Stage win = new Stage();
        win.initOwner(stage);
        win.initModality(Modality.APPLICATION_MODAL);
        win.setTitle("Generated Timetable");

        VBox box = new VBox(10);
        box.getStyleClass().add("popup");
        box.getChildren().add(msgLabel(
                g.warnings.isEmpty() ? "Generated with no warnings." : "Generated with warnings.",
                g.warnings.isEmpty() ? "ok" : "warn"));
        for (String w : g.warnings)
            box.getChildren().add(msgLabel(w, "warn"));

        Set<String> labs = labSet();
        String[][][] a = backend.timetable(1);
        String[][][] b = backend.timetable(2);

        Label ta = new Label("Section A");
        ta.getStyleClass().add("heading");
        Label tb = new Label("Section B");
        tb.getStyleClass().add("heading");
        box.getChildren().addAll(ta, buildGrid(a, "A", labs), tb, buildGrid(b, "B", labs));

        int clashes = countClashes(a, b);
        box.getChildren().add(msgLabel(clashes == 0
                ? "Teacher clash check: no teacher is in both sections at the same period."
                : "Teacher clash check: " + clashes + " clash(es) found.",
                clashes == 0 ? "ok" : "warn"));

        Button close = new Button("Close");
        close.setOnAction(e -> win.close());
        box.getChildren().add(close);

        ScrollPane sp = new ScrollPane(box);
        sp.setFitToWidth(true);
        Scene sc = new Scene(sp, 860, 700);
        sc.getStylesheets().addAll(stage.getScene().getStylesheets());
        win.setScene(sc);
        win.show();
    }

    private static int countClashes(String[][][] a, String[][][] b) {
        int n = 0;
        for (int d = 0; d < BackendClient.DAYS; d++)
            for (int p = 0; p < BackendClient.PERIODS; p++)
                if (!a[d][p][1].isEmpty() && a[d][p][1].equals(b[d][p][1]))
                    n++;
        return n;
    }

    // ---------- 5. Display Timetable ----------
    private Node timetablePanel() {
        if (!backend.isGenerated())
            return panel("Display Timetable", msgLabel("Generate the timetable first.", "warn"));

        ChoiceBox<String> sec = new ChoiceBox<>(
                FXCollections.observableArrayList("Section 1 (A)", "Section 2 (B)"));
        sec.getSelectionModel().selectFirst();
        VBox holder = new VBox();

        Runnable render = () -> {
            int s = sec.getSelectionModel().getSelectedIndex() + 1;
            try {
                holder.getChildren().setAll(buildGrid(backend.timetable(s), s == 1 ? "A" : "B", labSet()));
            } catch (IOException ex) {
                holder.getChildren().setAll(msgLabel("Backend error: " + ex.getMessage(), "err"));
            }
        };
        sec.getSelectionModel().selectedIndexProperty().addListener((o, a, b) -> render.run());
        render.run();

        return panel("Display Timetable", new HBox(8, new Label("Section:"), sec), holder);
    }

    // days as rows, periods as columns (same layout as the C console output)
    private GridPane buildGrid(String[][][] t, String secLetter, Set<String> labs) {
        GridPane g = new GridPane();
        g.getStyleClass().add("grid");
        g.add(headerCell(""), 0, 0);
        for (int p = 0; p < BackendClient.PERIODS; p++)
            g.add(headerCell("P" + (p + 1)), p + 1, 0);

        for (int d = 0; d < BackendClient.DAYS; d++) {
            g.add(headerCell(DAY_NAMES[d]), 0, d + 1);
            for (int p = 0; p < BackendClient.PERIODS; p++) {
                String subj = t[d][p][0], teacher = t[d][p][1];
                Label c = new Label(subj.isEmpty() ? "-" : subj + "\n" + teacher);
                c.getStyleClass().add("cell");
                if (subj.isEmpty())
                    c.getStyleClass().add("cell-empty");
                else
                    c.getStyleClass().add(labs.contains(key(secLetter, subj)) ? "cell-lab" : "cell-lec");
                c.setMaxWidth(Double.MAX_VALUE);
                c.setMaxHeight(Double.MAX_VALUE);
                GridPane.setHgrow(c, Priority.ALWAYS);
                g.add(c, p + 1, d + 1);
            }
        }
        return g;
    }

    private static Label headerCell(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("header-cell");
        l.setMaxWidth(Double.MAX_VALUE);
        return l;
    }
}