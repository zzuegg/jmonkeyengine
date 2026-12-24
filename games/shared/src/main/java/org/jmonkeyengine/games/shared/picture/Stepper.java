package org.jmonkeyengine.games.shared.picture;

import com.jme3.ui.Narrator;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ValueElement;
import java.util.List;
import java.util.function.Function;

/**
 * Lets the player step through a list of values, of which it shows one. A click, Enter or the button A goes on to the next
 * one, and the first comes after the last. Left and right are free to go to what lies beside it. With the mouse, two
 * arrows step in both directions.
 *
 * <p>Style sheets call it "stepper", with two labels ".arrow" and one ".value" between them.
 *
 * @param <T> the type of the values
 */
final class Stepper<T> extends ValueElement<T> {

    private final List<T> values;
    private final Function<T, String> text;
    private final Label shown = new Label("");

    Stepper(List<T> values, T value, Function<T, String> text) {
        super("stepper", value);
        this.values = List.copyOf(values);
        this.text = text;
        add(arrow("‹", -1), shown.addClass("value"), arrow("›", 1));
        getInteraction().setFocusable(true);
        onClick(event -> {
            event.consume();
            step(1);
        });
        onValueChanged();
    }

    private UiElement arrow(String text, int step) {
        return new Label(text).addClass("arrow").onClick(event -> {
            event.consume();
            step(step);
        });
    }

    private void step(int step) {
        if (isEnabled() && !values.isEmpty()) {
            // A value from another computer may not be in the list.
            int now = Math.max(values.indexOf(getValue()), step < 0 ? 0 : -1);
            edit(values.get(Math.floorMod(now + step, values.size())));
        }
    }

    @Override
    protected void onValueChanged() {
        shown.setText(text.apply(getValue()));
    }

    @Override
    protected String getSpokenValue(Narrator narrator) {
        return shown.getText();
    }
}
