/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.ui.editor;

import com.jme3.asset.TextureKey;
import com.jme3.light.Light;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.ColorField;
import com.jme3.ui.widget.DateField;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.ScrollPane;
import com.jme3.ui.widget.TextField;
import com.jme3.ui.widget.TimeField;
import com.jme3.ui.widget.ValueElement;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shows the properties of something and lets the user change them. The values
 * are read in every frame, so changes from elsewhere show at once. If a setter
 * throws an exception, it is logged, and the old value shows again, in a text
 * field once it loses the keyboard. An undo step whose setter throws counts as
 * undone. Style sheets
 * call it "property-panel", and what is in it "property-section",
 * "section-title" and "property".
 */
public class PropertyPanel extends UiElement {

    /**
     * A property of several objects. The widget shows the one of the last
     * object, and what the user enters goes to all of them.
     */
    private static final class Shared<T> {
        private final List<Supplier<T>> getters = new ArrayList<>();
        private final List<Consumer<T>> setters = new ArrayList<>();
        /** Read and write what undoing brings back, which can be more than the value of the widget. */
        private final List<Supplier<?>> savers = new ArrayList<>();
        private final List<Consumer<Object>> restorers = new ArrayList<>();
        private Class<?> widget;
        /** The row that shows it. */
        private UiElement row;
        private final String name;
        /** Whether a setter has failed in this change, because a drag would fill the log. */
        private boolean failed;

        Shared(String name) {
            this.name = name;
        }

        T get() {
            return getters.get(getters.size() - 1).get();
        }

        boolean isMixed() {
            T value = get();
            for (int i = 0; i < getters.size() - 1; i++) {
                if (!Objects.equals(getters.get(i).get(), value)) {
                    return true;
                }
            }
            return false;
        }

        List<Object> save() {
            List<Object> states = new ArrayList<>(savers.size());
            savers.forEach(saver -> states.add(saver.get()));
            return states;
        }

        void restore(List<Object> states) {
            for (int i = 0; i < restorers.size(); i++) {
                set(restorers.get(i), states.get(i));
            }
        }

        /** Undoes or redoes, which is a change of its own. */
        void undo(List<Object> states) {
            failed = false;
            restore(states);
            failed = false;
        }

        void setAll(T value) {
            setters.forEach(setter -> set(setter, value));
        }

        /** Many setters throw if they don't like a value. This must not stop the application, or skip other objects. */
        private <V> void set(Consumer<V> setter, V value) {
            try {
                setter.accept(value);
            } catch (RuntimeException ex) {
                if (!failed) {
                    failed = true;
                    LOGGER.log(Level.WARNING, "Cannot set \"" + name + "\" to " + value, ex);
                }
            }
        }
    }

    /**
     * A rotation and the angles that are shown for it. Many angles give the
     * same rotation, so the ones that were entered are kept.
     */
    private static final class Angles {

        /** What undoing brings back: one angle alone means something else with other angles around it. */
        private static final class State {
            private final Quaternion rotation;
            private final Vector3f angles;

            State(Quaternion rotation, Vector3f angles) {
                this.rotation = rotation;
                this.angles = angles;
            }

            @Override
            public boolean equals(Object other) {
                // Calculated again from the same angles, a rotation can differ in the last digit.
                return other instanceof State && isSame(rotation, ((State) other).rotation)
                        && angles.equals(((State) other).angles);
            }

            @Override
            public int hashCode() {
                return angles.hashCode();
            }

            @Override
            public String toString() {
                return angles + " degrees";
            }
        }

        private final Supplier<Quaternion> getter;
        private final Consumer<Quaternion> setter;
        private final Vector3f shown = new Vector3f();
        /** The rotation that the shown angles are for. */
        private final Quaternion last = new Quaternion(0, 0, 0, 0);

        Angles(Supplier<Quaternion> getter, Consumer<Quaternion> setter) {
            this.getter = getter;
            this.setter = setter;
        }

        private boolean isShown() {
            return isSame(getter.get(), last);
        }

        private static boolean isSame(Quaternion a, Quaternion b) {
            return Math.abs(a.dot(b)) >= 0.999999f;
        }

        Vector3f get() {
            if (!isShown()) {
                Quaternion q = getter.get();
                float[] a = q.toAngles(null);
                shown.set(a[0], a[1], a[2]).multLocal(FastMath.RAD_TO_DEG);
                last.set(q);
            }
            return shown;
        }

        void set(Vector3f v) {
            apply(new Quaternion().fromAngles(v.x * FastMath.DEG_TO_RAD, v.y * FastMath.DEG_TO_RAD,
                    v.z * FastMath.DEG_TO_RAD), v);
        }

        State save() {
            Vector3f angles = get().clone();
            return new State(getter.get().clone(), angles);
        }

        void restore(Object state) {
            apply(((State) state).rotation, ((State) state).angles);
        }

        private void apply(Quaternion rotation, Vector3f angles) {
            Vector3f oldAngles = shown.clone();
            Quaternion old = last.clone();
            Quaternion before = getter.get().clone();
            setter.accept(rotation.clone());
            shown.set(angles);
            last.set(rotation);
            if (!isShown() || getter.get().equals(before) && !rotation.equals(before)) {
                // The setter has refused it.
                shown.set(oldAngles);
                last.set(old);
            }
        }
    }

    private static final Logger LOGGER = Logger.getLogger(PropertyPanel.class.getName());

    private History history;
    private AssetLibrary assets;
    private UiElement section;
    /** The properties of the objects that {@link #each} describes, by section and name, or null. */
    private Map<String, Shared<?>> shared;
    private List<Shared<?>> pending = new ArrayList<>();
    private String sectionTitle = "";
    /** The titles of the groups that the user has closed. */
    private final Set<String> folded = new HashSet<>();
    /** How often each name was used for the current object, because two lights can have the same one. */
    private final Map<String, Integer> used = new HashMap<>();
    private int pass;
    /** What the methods return for all objects but the first, which need no widgets of their own. */
    private final Map<Class<?>, ValueElement<?>> spare = new HashMap<>();

    /**
     * Creates an empty panel.
     */
    public PropertyPanel() {
        super("property-panel");
    }

    /**
     * Remembers all changes so that they can be undone. Set this before adding
     * properties.
     *
     * @param history remembers the changes, or null
     * @return this panel
     */
    public PropertyPanel setHistory(History history) {
        this.history = history;
        return this;
    }

    /**
     * Lets the user choose textures and other assets. Set this before adding
     * properties.
     *
     * @param assets the assets to choose from, or null
     * @return this panel
     */
    public PropertyPanel setAssets(AssetLibrary assets) {
        this.assets = assets;
        return this;
    }

    /**
     * Adds the name of an asset, which needs {@link #setAssets}.
     *
     * @param name the name of the property
     * @param kind which assets are possible, or null for all
     * @param getter reads the name of the asset, or an empty string for none
     * @param setter writes the name of the asset, or an empty string for none
     * @return this panel
     */
    public PropertyPanel asset(String name, Asset.Kind kind, Supplier<String> getter, Consumer<String> setter) {
        if (assets == null) {
            throw new IllegalStateException("The panel needs a library to choose assets from");
        }
        return row(name, bind(name, AssetField.class, () -> new AssetField(assets, kind, getter.get()), getter,
                setter));
    }

    /**
     * Takes all properties out. Groups that the user has folded are folded again as soon as
     * the panel gets groups with the same titles.
     */
    public void clear() {
        detachAllChildren();
        section = null;
    }

    /**
     * Starts a group of properties that the user can fold.
     *
     * @param title the title
     * @return this panel
     */
    public PropertyPanel section(String title) {
        sectionTitle = unique(title);
        if (pass > 0) {
            return this;
        }
        UiElement body = new UiElement("section-body");
        Icon arrow = new Icon("chevron-down");
        UiElement head = new UiElement("section-title").add(arrow, new Label(title));
        UiElement group = new UiElement("property-section").add(head, body);
        head.getInteraction().setFocusable(true);
        String key = sectionTitle;
        Consumer<Boolean> open = shown -> {
            body.setShown(shown);
            head.setState("expanded", shown);
            head.setState("collapsed", !shown);
            arrow.setSymbol(shown ? "chevron-down" : "chevron-right");
        };
        open.accept(!folded.contains(key));
        head.onClick(e -> {
            e.consume();
            open.accept(!body.isShown());
            if (body.isShown()) {
                folded.remove(key);
            } else {
                folded.add(key);
            }
        });
        add(group);
        section = body;
        return this;
    }

    /**
     * Adds any element with a name.
     *
     * @param name the name
     * @param editor the element
     * @return this panel
     */
    public PropertyPanel row(String name, UiElement editor) {
        List<Shared<?>> properties = pending;
        pending = new ArrayList<>();
        if (pass > 0) {
            return this;
        }
        UiElement row = new UiElement("property").add(new Label(name).addClass("name"), editor.addClass("editor"));
        // A value is named by itself. What is in other elements comes after the name, for example that of a button.
        UiElement named = editor instanceof ValueElement ? editor : row;
        if (named.getInteraction().getSpokenName().isEmpty()) {
            named.getInteraction().setSpokenName(name);
        }
        if (shared != null) {
            properties.forEach(property -> property.row = row);
        }
        if (shared != null && properties.isEmpty()) {
            // Nothing is known about an element of the application, so it can only be for one object.
            Shared<?> element = new Shared<>(name);
            element.row = row;
            shared.put(unique(sectionTitle + '/' + name + "/element"), element);
        }
        (section == null ? this : section).add(row);
        return this;
    }

    /**
     * Adds the properties that several objects have in common. What the user
     * enters goes to all of them. While they differ, a dash is shown, and the
     * widget has the state "mixed".
     *
     * <pre>panel.each(lights, light -&gt; panel.section("Light").bean(light));</pre>
     *
     * @param <O> the type of the objects
     * @param objects the objects
     * @param describe adds the properties of one object to this panel;
     *     properties are the same if their sections, names and types are
     * @return this panel
     */
    public <O> PropertyPanel each(Collection<? extends O> objects, Consumer<? super O> describe) {
        if (shared != null) {
            throw new IllegalStateException("The properties of several objects are being added already");
        }
        shared = new LinkedHashMap<>();
        try {
            for (O object : objects) {
                sectionTitle = "";
                used.clear();
                describe.accept(object);
                pass++;
            }
            for (Shared<?> property : shared.values()) {
                if (property.getters.size() != objects.size() && objects.size() > 1) {
                    property.row.removeFromParent();
                }
            }
        } finally {
            // The history keeps the properties, but must not keep the panel.
            shared.values().forEach(property -> property.row = null);
            shared = null;
            spare.clear();
            pass = 0;
        }
        for (UiElement group : new ArrayList<>(getElements())) {
            boolean isSection = group.getElements().size() == 2 && group.getElements().get(1).getChildren().isEmpty();
            if (isSection && objects.size() > 1) {
                group.removeFromParent();
            }
        }
        return this;
    }

    private String unique(String name) {
        return shared == null ? name : name + '#' + used.merge(name, 1, Integer::sum);
    }

    /** Collects the property if there are several objects. */
    @SuppressWarnings("unchecked")
    private <T> Shared<T> share(String name, Class<?> type, Supplier<T> getter, Consumer<T> setter,
            Supplier<?> saver, Consumer<Object> restorer) {
        Shared<T> property = null;
        if (shared != null) {
            String key = unique(sectionTitle + '/' + name + '/' + pending.size());
            if (pass == 0) {
                property = new Shared<>(name);
                shared.put(key, property);
            } else {
                property = (Shared<T>) shared.get(key);
                if (property == null || property.getters.size() != pass || property.widget != type) {
                    // Another object before does not have it.
                    property = new Shared<>(name);
                }
            }
        }
        if (property == null) {
            property = new Shared<>(name);
        }
        property.widget = type;
        property.getters.add(getter);
        property.setters.add(setter);
        property.savers.add(saver);
        property.restorers.add(restorer);
        pending.add(property);
        return property;
    }

    /** Connects a widget, and remembers its changes if there is a history. */
    @SuppressWarnings("unchecked")
    private <T, W extends ValueElement<T>> W bind(String name, Class<? super W> type, Supplier<W> maker,
            Supplier<T> getter, Consumer<T> setter) {
        return bind(name, type, maker, getter, setter, getter, state -> setter.accept((T) state));
    }

    /** Connects a widget whose changes are undone by bringing back a state, not only its value. */
    @SuppressWarnings("unchecked")
    private <T, W extends ValueElement<T>> W bind(String name, Class<? super W> type, Supplier<W> maker,
            Supplier<T> getter, Consumer<T> setter, Supplier<?> saver, Consumer<Object> restorer) {
        Shared<T> property = share(name, type, getter, setter, saver, restorer);
        if (pass > 0) {
            return (W) spare.computeIfAbsent(type, t -> maker.get());
        }
        W widget = maker.get();
        // One key press or click chooses these. Others change step by step.
        boolean atOnce = widget instanceof CheckBox || widget instanceof Dropdown;
        History h = history;
        Supplier<T> source = () -> {
            widget.setMixed(property.isMixed());
            return property.get();
        };
        // What the objects had before the change that is not finished yet.
        AtomicReference<List<Object>> first = new AtomicReference<>();
        Consumer<Runnable> change = action -> {
            List<Object> before = property.save();
            first.compareAndSet(null, before);
            action.run();
            if (h != null) {
                // The setter can have refused the value.
                h.changed(name, widget, before, property.save(), property::undo);
            }
        };
        Runnable finish = () -> {
            first.set(null);
            property.failed = false;
            if (h != null) {
                h.finish();
            }
        };
        widget.bind(source, value -> {
            change.accept(() -> property.setAll(value));
            if (atOnce) {
                finish.run();
            }
        });
        widget.onFinish(finish);
        widget.onCancel(() -> {
            List<Object> old = first.get();
            if (old != null) {
                change.accept(() -> property.restore(old));
            }
        });
        widget.on(EventType.POINTER_CANCEL, e -> finish.run());
        widget.on(EventType.POINTER_UP, e -> finish.run());
        widget.on(EventType.BLUR, e -> finish.run());
        return widget;
    }

    /**
     * Adds a number.
     *
     * @param name the name
     * @param getter reads the number
     * @param setter writes the number
     * @return the widget, to set its range and step
     */
    public NumberField number(String name, DoubleSupplier getter, DoubleConsumer setter) {
        NumberField field = bind(name, NumberField.class, () -> new NumberField(getter.getAsDouble()),
                getter::getAsDouble, setter::accept);
        row(name, field);
        return field;
    }

    /**
     * Adds a switch.
     *
     * @param name the name
     * @param getter reads the value
     * @param setter writes the value
     * @return this panel
     */
    public PropertyPanel flag(String name, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return row(name, bind(name, CheckBox.class, () -> new CheckBox("", getter.get()), getter, setter));
    }

    /**
     * Adds a text.
     *
     * @param name the name
     * @param getter reads the text
     * @param setter writes the text
     * @return this panel
     */
    public PropertyPanel text(String name, Supplier<String> getter, Consumer<String> setter) {
        return row(name, bind(name, TextField.class, () -> new TextField(getter.get()), getter, setter));
    }

    /**
     * Adds a choice between the constants of an enum. MEDIUM shows as "Medium",
     * unless the enum has a toString method of its own.
     *
     * @param <E> the enum
     * @param name the name
     * @param getter reads the constant, which must not be null
     * @param setter writes the constant
     * @return this panel
     */
    public <E extends Enum<E>> PropertyPanel choice(String name, Supplier<E> getter, Consumer<E> setter) {
        return row(name, this.<E, Dropdown<E>>bind(name, Dropdown.class, () -> {
            E value = getter.get();
            return new Dropdown<>(Arrays.asList(value.getDeclaringClass().getEnumConstants()), value,
                    PropertyPanel::textOf);
        }, getter, setter));
    }

    /**
     * Adds a date.
     *
     * @param name the name
     * @param getter reads the date, which can be null for none
     * @param setter writes the date
     * @return the widget, to set its range
     */
    public DateField date(String name, Supplier<LocalDate> getter, Consumer<LocalDate> setter) {
        DateField field = bind(name, DateField.class, () -> new DateField(getter.get()), getter, setter);
        row(name, field);
        return field;
    }

    /**
     * Adds a time of the day.
     *
     * @param name the name
     * @param getter reads the time, which can be null for none
     * @param setter writes the time
     * @return the widget, to set its range
     */
    public TimeField time(String name, Supplier<LocalTime> getter, Consumer<LocalTime> setter) {
        TimeField field = bind(name, TimeField.class, () -> new TimeField(getter.get()), getter, setter);
        row(name, field);
        return field;
    }

    /**
     * Adds a color.
     *
     * @param name the name
     * @param getter reads the color, in linear space as the engine uses it
     * @param setter writes the color, in linear space
     * @return this panel
     */
    public PropertyPanel color(String name, Supplier<ColorRGBA> getter, Consumer<ColorRGBA> setter) {
        // The widget shows sRGB. Only new values are converted back, so nothing drifts.
        return row(name, bind(name, ColorField.class, () -> new ColorField(getter.get().getAsSrgb()),
                () -> getter.get().getAsSrgb(), c -> setter.accept(new ColorRGBA().setAsSrgb(c.r, c.g, c.b, c.a))));
    }

    /**
     * Adds colors along a line.
     *
     * @param name the name
     * @param getter reads the gradient
     * @param setter writes the gradient
     * @return this panel
     */
    public PropertyPanel gradient(String name, Supplier<Gradient> getter, Consumer<Gradient> setter) {
        return row(name, bind(name, GradientField.class, () -> new GradientField(getter.get()), getter, setter));
    }

    /**
     * Adds three numbers.
     *
     * @param name the name
     * @param step the change for each pixel of dragging
     * @param getter reads the vector
     * @param setter writes the vector
     * @return this panel
     */
    public PropertyPanel vector(String name, double step, Supplier<Vector3f> getter, Consumer<Vector3f> setter) {
        return vector(name, step, getter, setter, null);
    }

    /** Adds three numbers. With angles, undoing one of them brings back the whole rotation. */
    private PropertyPanel vector(String name, double step, Supplier<Vector3f> getter, Consumer<Vector3f> setter,
            Angles angles) {
        UiElement fields = pass > 0 ? null : new UiElement("vector-field");
        String[] axes = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            int axis = i;
            Supplier<NumberField> maker = () -> {
                NumberField field = new NumberField(0).setPrefix(axes[axis]).setStep(step);
                field.addClass(axes[axis].toLowerCase(Locale.ROOT));
                return field;
            };
            Supplier<Double> read = () -> (double) getter.get().get(axis);
            Consumer<Double> write = v -> {
                Vector3f next = getter.get().clone();
                next.set(axis, v.floatValue());
                setter.accept(next);
            };
            NumberField field = angles == null ? bind(name, NumberField.class, maker, read, write)
                    : bind(name, NumberField.class, maker, read, write, angles::save, angles::restore);
            if (fields != null) {
                fields.add(field);
            }
        }
        return row(name, fields);
    }

    /**
     * Adds a rotation, shown as angles around the axes.
     *
     * @param name the name
     * @param getter reads the rotation
     * @param setter writes the rotation
     * @return this panel
     */
    public PropertyPanel rotation(String name, Supplier<Quaternion> getter, Consumer<Quaternion> setter) {
        Angles angles = new Angles(getter, setter);
        return vector(name, 1, angles::get, angles::set, angles);
    }

    /**
     * Adds everything that is usually changed about a part of the scene: its
     * name, transform, rendering, material and lights.
     *
     * @param spatial the part of the scene
     * @return this panel
     */
    public PropertyPanel spatial(Spatial spatial) {
        section("Object");
        text("Name", () -> spatial.getName() == null ? "" : spatial.getName(), spatial::setName);
        section("Transform");
        vector("Position", 0.02, spatial::getLocalTranslation, spatial::setLocalTranslation);
        rotation("Rotation", spatial::getLocalRotation, spatial::setLocalRotation);
        vector("Scale", 0.01, spatial::getLocalScale, spatial::setLocalScale);
        section("Rendering");
        choice("Culling", spatial::getLocalCullHint, spatial::setCullHint);
        choice("Shadows", spatial::getLocalShadowMode, (ShadowMode mode) -> spatial.setShadowMode(mode));
        choice("Bucket", spatial::getLocalQueueBucket, (Bucket bucket) -> spatial.setQueueBucket(bucket));
        if (spatial instanceof Geometry && ((Geometry) spatial).getMaterial() != null) {
            material(((Geometry) spatial).getMaterial());
        }
        for (Light light : spatial.getLocalLightList()) {
            section(light.getName() == null || light.getName().isEmpty() ? light.getType() + " light"
                    : light.getName());
            bean(light);
        }
        return this;
    }

    /**
     * Adds what several parts of a scene have in common.
     *
     * @param spatials the parts of the scene
     * @return this panel
     */
    public PropertyPanel spatials(Collection<? extends Spatial> spatials) {
        return each(spatials, this::spatial);
    }

    /**
     * Adds the parameters of a material that have a number, a switch, a vector
     * or a color.
     *
     * @param material the material
     * @return this panel
     */
    public PropertyPanel material(Material material) {
        section("Material");
        List<MatParam> params = new ArrayList<>(material.getMaterialDef().getMaterialParams());
        params.sort(Comparator.comparing(MatParam::getName));
        for (MatParam definition : params) {
            String name = definition.getName();
            VarType type = definition.getVarType();
            Object value = material.getParamValue(name);
            if (type == VarType.Texture2D && assets != null) {
                texture(material, name);
            } else if (value == null) {
                // Setting an unused parameter would switch on a feature of the shader.
                continue;
            }
            if (value instanceof Float) {
                number(words(name), this.<Float>param(material, name)::get,
                        v -> material.setFloat(name, (float) v)).setStep(0.01);
            } else if (value instanceof Boolean) {
                flag(words(name), param(material, name), v -> material.setBoolean(name, v));
            } else if (value instanceof Integer) {
                number(words(name), this.<Integer>param(material, name)::get,
                        v -> material.setInt(name, (int) v)).setDecimals(0).setStep(0.2);
            } else if (value instanceof ColorRGBA) {
                color(words(name), param(material, name), v -> material.setColor(name, v));
            } else if (type == VarType.Vector3) {
                vector(words(name), 0.01, param(material, name),
                        v -> material.setVector3(name, v));
            }
        }
        return this;
    }

    private void texture(Material material, String name) {
        // Textures inside of models can't be loaded again, so all that were used are kept.
        Map<String, Texture> known = new HashMap<>();
        // The coordinates of a model fit to textures that were loaded the same way.
        boolean[] flipped = {true};
        asset(words(name), Asset.Kind.IMAGE, () -> {
            Texture texture = material.getParamValue(name);
            if (texture == null) {
                return "";
            }
            String key = texture.getKey() == null ? words(name) + " (no file)" : texture.getKey().getName();
            known.put(key, texture);
            if (texture.getKey() instanceof TextureKey) {
                flipped[0] = ((TextureKey) texture.getKey()).isFlipY();
            }
            return key;
        }, asset -> {
            if (asset.isEmpty()) {
                material.clearParam(name);
                return;
            }
            Texture texture = known.get(asset);
            if (texture == null) {
                try {
                    texture = assets.getAssetManager().loadTexture(new TextureKey(asset, flipped[0]));
                } catch (RuntimeException ex) {
                    // A damaged file must not stop the editor. The field shows the old one again.
                    LOGGER.log(Level.WARNING, "Cannot use the texture " + asset, ex);
                    return;
                }
                texture.setWrap(Texture.WrapMode.Repeat);
            }
            material.setTexture(name, texture);
        });
    }

    /** Reads a parameter. The last value stays while the parameter is cleared. */
    private <T> Supplier<T> param(Material material, String name) {
        AtomicReference<T> last = new AtomicReference<>(material.getParamValue(name));
        return () -> {
            T now = material.getParamValue(name);
            if (now != null) {
                last.set(now);
            }
            return last.get();
        };
    }

    /**
     * Adds all properties of an object that have a public method to read and
     * one to write them, such as getRadius and setRadius. Numbers, switches,
     * texts, enums, vectors, rotations and colors are supported.
     *
     * @param object the object
     * @return this panel
     */
    public PropertyPanel bean(Object object) {
        Method[] methods = object.getClass().getMethods();
        Arrays.sort(methods, Comparator.comparing(Method::getName));
        for (Method setter : methods) {
            if (!setter.getName().startsWith("set") || setter.getParameterCount() != 1
                    || setter.getName().length() < 4) {
                continue;
            }
            String name = setter.getName().substring(3);
            Class<?> type = setter.getParameterTypes()[0];
            Method getter = getter(object.getClass(), name, type);
            if (getter != null) {
                property(object, words(name), type, getter, setter);
            }
        }
        return this;
    }

    private static Method getter(Class<?> owner, String name, Class<?> type) {
        for (String prefix : new String[]{"get", "is"}) {
            try {
                Method m = owner.getMethod(prefix + name);
                return m.getReturnType() == type ? m : null;
            } catch (NoSuchMethodException ex) {
                // Try the other prefix.
                continue;
            }
        }
        return null;
    }

    private static Object call(Object object, Method method, Object... arguments) {
        try {
            return method.invoke(object, arguments);
        } catch (IllegalAccessException | InvocationTargetException ex) {
            throw new IllegalStateException("Cannot call " + method, ex);
        }
    }

    private void property(Object o, String name, Class<?> type, Method get, Method set) {
        if (type == boolean.class) {
            flag(name, () -> (Boolean) call(o, get), v -> call(o, set, v));
        } else if (type == float.class) {
            number(name, () -> (Float) call(o, get), v -> call(o, set, (float) v)).setStep(0.05);
        } else if (type == double.class) {
            number(name, () -> (Double) call(o, get), v -> call(o, set, v)).setStep(0.05);
        } else if (type == int.class) {
            number(name, () -> (Integer) call(o, get), v -> call(o, set, (int) v)).setDecimals(0).setStep(0.2);
        } else if (type == String.class) {
            text(name, () -> call(o, get) == null ? "" : (String) call(o, get), v -> call(o, set, v));
        } else if (call(o, get) == null) {
            return;
        } else if (type.isEnum()) {
            enumeration(o, name, get, set);
        } else if (type == Vector3f.class) {
            vector(name, 0.02, () -> (Vector3f) call(o, get), v -> call(o, set, v));
        } else if (type == Quaternion.class) {
            rotation(name, () -> (Quaternion) call(o, get), v -> call(o, set, v));
        } else if (type == ColorRGBA.class) {
            color(name, () -> (ColorRGBA) call(o, get), v -> call(o, set, v));
        }
    }

    private void enumeration(Object o, String name, Method get, Method set) {
        List<Object> options = Arrays.asList(get.getReturnType().getEnumConstants());
        row(name, this.<Object, Dropdown<Object>>bind(name, Dropdown.class,
                () -> new Dropdown<>(options, call(o, get), PropertyPanel::textOf), () -> call(o, get),
                v -> call(o, set, v)));
    }

    /** Makes a text from an enum constant: CAST_AND_RECEIVE and CastAndReceive become "Cast and receive". */
    static String textOf(Object constant) {
        String text = String.valueOf(constant);
        if (!(constant instanceof Enum) || !text.equals(((Enum<?>) constant).name())) {
            return text;
        }
        if (Character.isLowerCase(text.charAt(0))) {
            // A name with a spelling of its own, such as sRGB.
            return text;
        }
        if (!text.equals(text.toUpperCase(Locale.ROOT))) {
            return words(text).replace("_ ", " ").replace('_', ' ');
        }
        return text.charAt(0) + text.substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** Turns "SpotRange" into "Spot range". */
    static String words(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean start = i > 0 && Character.isUpperCase(c) && (Character.isLowerCase(name.charAt(i - 1))
                    || i + 1 < name.length() && Character.isLowerCase(name.charAt(i + 1)));
            if (start) {
                sb.append(' ');
            }
            boolean single = i + 1 >= name.length() || !Character.isUpperCase(name.charAt(i + 1));
            sb.append(start && single ? Character.toLowerCase(c) : i == 0 ? Character.toUpperCase(c) : c);
        }
        return sb.toString();
    }

    /**
     * Shows this panel in a scroll pane that fills its parent.
     *
     * @return the pane
     */
    public UiElement scrolling() {
        return new ScrollPane(this).css("flex: 1");
    }
}
