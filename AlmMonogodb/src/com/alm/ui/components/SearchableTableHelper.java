package com.alm.ui.components;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

import java.util.List;
import java.util.function.Predicate;

/**
 * SearchableTableHelper — adds a live text-filter search bar above any TableView.
 *
 * Works with any POJO row type. The caller provides a predicate factory that
 * tests whether a row matches a search query string.
 *
 * ── Usage ────────────────────────────────────────────────────────────────────
 *
 *   // 1. Create the helper for your table type
 *   SearchableTableHelper<LeaveRow> helper = new SearchableTableHelper<>(
 *       row -> query ->
 *           row.getUserId().toLowerCase().contains(query)  ||
 *           row.getLeaveType().toLowerCase().contains(query) ||
 *           row.getStatus().toLowerCase().contains(query)
 *   );
 *
 *   // 2. Build the search bar (returns an HBox to add above the table)
 *   HBox searchBar = helper.buildSearchBar();
 *
 *   // 3. Wrap the TableView with filtered data
 *   TableView<LeaveRow> table = helper.wrap(tableView, initialData);
 *
 *   // 4. Add to layout
 *   contentArea.getChildren().addAll(searchBar, table);
 *
 *   // 5. Replace data when reloading
 *   helper.setItems(newList);
 *
 * ── Design ───────────────────────────────────────────────────────────────────
 * Uses JavaFX FilteredList + SortedList so the TableView's built-in column
 * sorting still works after filtering. The search bar and table stay in sync
 * automatically once wired up.
 */
public class SearchableTableHelper<T> {

    // ── Style constants (Modern Light palette) ────────────────────────────────
    private static final String INPUT  = "#f1f5f9";
    private static final String TXT    = "#0f172a";
    private static final String MUTED  = "#64748b";
    private static final String BORDER = "#e2e8f0";
    private static final String ACCENT = "#6366f1";

    /** Factory: given a row T, returns a Predicate<String> that tests query strings. */
    public interface MatcherFactory<T> {
        Predicate<String> matcherFor(T row);
    }

    private final MatcherFactory<T>       matcherFactory;
    private ObservableList<T>             allItems;
    private FilteredList<T>               filteredItems;
    private Label                         countLabel;
    private TextField                     searchField;

    public SearchableTableHelper(MatcherFactory<T> matcherFactory) {
        this.matcherFactory = matcherFactory;
        this.allItems       = FXCollections.observableArrayList();
        this.filteredItems  = new FilteredList<>(allItems, p -> true);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Builds the search bar HBox. Call once and add above the table in your layout.
     */
    public HBox buildSearchBar() {
        searchField = new TextField();
        searchField.setPromptText("🔍  Search…");
        searchField.setStyle(
                "-fx-background-color:" + INPUT + ";" +
                "-fx-text-fill:" + TXT + ";" +
                "-fx-prompt-text-fill:" + MUTED + ";" +
                "-fx-background-radius:8;" +
                "-fx-border-color:" + BORDER + ";" +
                "-fx-border-radius:8;" +
                "-fx-padding:8 14;" +
                "-fx-font-size:13px;");
        HBox.setHgrow(searchField, Priority.ALWAYS);

        // Focus glow
        searchField.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (isFocused) {
                searchField.setEffect(new DropShadow(BlurType.GAUSSIAN,
                        Color.web(ACCENT, 0.35), 8, 0, 0, 0));
            } else {
                searchField.setEffect(null);
            }
        });

        countLabel = new Label();
        countLabel.setTextFill(Color.web(MUTED));
        countLabel.setFont(Font.font("Segoe UI", 12));

        Button clearBtn = new Button("✕");
        clearBtn.setStyle(
                "-fx-background-color:transparent;" +
                "-fx-text-fill:" + MUTED + ";" +
                "-fx-cursor:hand;" +
                "-fx-font-size:12px;" +
                "-fx-padding:4 8;");
        clearBtn.setOnAction(e -> searchField.clear());
        clearBtn.visibleProperty().bind(
                searchField.textProperty().isNotEmpty());

        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            String lower = newVal == null ? "" : newVal.trim().toLowerCase();
            if (lower.isEmpty()) {
                filteredItems.setPredicate(p -> true);
            } else {
                filteredItems.setPredicate(row ->
                        matcherFactory.matcherFor(row).test(lower));
            }
            updateCountLabel();
        });

        HBox bar = new HBox(8, searchField, clearBtn, countLabel);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(0, 0, 8, 0));
        return bar;
    }

    /**
     * Wraps a TableView with the filtered+sorted data source.
     * Must be called AFTER buildSearchBar().
     * Loads initialItems into the table.
     *
     * @return The same tableView, now backed by FilteredList.
     */
    public TableView<T> wrap(TableView<T> tableView, List<T> initialItems) {
        allItems.setAll(initialItems);
        SortedList<T> sorted = new SortedList<>(filteredItems);
        sorted.comparatorProperty().bind(tableView.comparatorProperty());
        tableView.setItems(sorted);
        updateCountLabel();
        return tableView;
    }

    /**
     * Replaces all data. The filter and sort state are preserved.
     * Call this when you reload data from the DB.
     */
    public void setItems(List<T> items) {
        allItems.setAll(items);
        // Re-apply the current filter predicate
        String current = searchField != null ? searchField.getText().trim().toLowerCase() : "";
        if (current.isEmpty()) {
            filteredItems.setPredicate(p -> true);
        } else {
            filteredItems.setPredicate(row ->
                    matcherFactory.matcherFor(row).test(current));
        }
        updateCountLabel();
    }

    /** Returns the underlying mutable list (add/remove directly if needed). */
    public ObservableList<T> getAllItems() { return allItems; }

    /** Returns the filtered list (read-only reference). */
    public FilteredList<T> getFilteredItems() { return filteredItems; }

    /** Clears the search box and shows all items. */
    public void clearSearch() {
        if (searchField != null) searchField.clear();
    }

    // ── Private ───────────────────────────────────────────────────────────────

    private void updateCountLabel() {
        if (countLabel == null) return;
        int total    = allItems.size();
        int showing  = filteredItems.size();
        if (total == showing) {
            countLabel.setText(total + " record" + (total == 1 ? "" : "s"));
        } else {
            countLabel.setText(showing + " of " + total);
        }
    }
}

// Inline Button used only inside this file — avoids importing FacultyDashboard's btn()
class Button extends javafx.scene.control.Button {
    Button(String text) { super(text); }
}