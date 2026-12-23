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
import com.jme3.ui.UiElement;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.CheckBox;
import com.jme3.ui.widget.ColorField;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Icon;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.NumberField;
import com.jme3.ui.widget.ScrollPane;
import com.jme3.ui.widget.TextField;
import com.jme3.ui.widget.ValueElement;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * Shows the properties of something and lets the user change them. The values
 * are read in every frame, so changes from elsewhere show at once. Style sheets
 * call it "property-panel", and what is in it "property-section",
 * "section-title" and "property".
 */
public class PropertyPanel extends UiElement {

    private History history;
    private UiElement section;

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
     * Takes all properties out.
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
        UiElement body = new UiElement("section-body");
        Icon arrow = new Icon("chevron-down");
        UiElement head = new UiElement("section-title").add(arrow, new Label(title));
        UiElement group = new UiElement("property-section").add(head, body);
        head.getInteraction().setFocusable(true);
        head.onClick(e -> {
            e.consume();
            body.setShown(!body.isShown());
            arrow.setSymbol(body.isShown() ? "chevron-down" : "chevron-right");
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
        UiElement row = new UiElement("property").add(new Label(name).addClass("name"), editor.addClass("editor"));
        (section == null ? this : section).add(row);
        return this;
    }

    /** Connects a widget, and remembers its changes if there is a history. */
    private <T, W extends ValueElement<T>> W bind(String name, W widget, Supplier<T> getter, Consumer<T> setter) {
        // One key press or click chooses these. Others change step by step.
        boolean atOnce = widget instanceof CheckBox || widget instanceof Dropdown;
        History h = history;
        if (h == null) {
            widget.bind(getter, setter);
        } else {
            widget.bind(getter, value -> {
                T before = getter.get();
                setter.accept(value);
                h.changed(name, widget, before, value, setter);
                if (atOnce) {
                    h.finish();
                }
            });
            widget.on(EventType.POINTER_CANCEL, e -> h.finish());
            widget.on(EventType.POINTER_UP, e -> h.finish());
            widget.on(EventType.BLUR, e -> h.finish());
        }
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
        NumberField field = bind(name, new NumberField(getter.getAsDouble()), getter::getAsDouble,
                setter::accept);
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
        return row(name, bind(name, new CheckBox("", getter.get()), getter, setter));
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
        return row(name, bind(name, new TextField(getter.get()), getter, setter));
    }

    /**
     * Adds a choice between the constants of an enum.
     *
     * @param <E> the enum
     * @param name the name
     * @param getter reads the constant, which must not be null
     * @param setter writes the constant
     * @return this panel
     */
    public <E extends Enum<E>> PropertyPanel choice(String name, Supplier<E> getter, Consumer<E> setter) {
        return row(name, bind(name, Dropdown.of(getter.get()), getter, setter));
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
        return row(name, bind(name, new ColorField(getter.get().getAsSrgb()), () -> getter.get().getAsSrgb(),
                c -> setter.accept(new ColorRGBA().setAsSrgb(c.r, c.g, c.b, c.a))));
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
        UiElement fields = new UiElement("vector-field");
        String[] axes = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            int axis = i;
            NumberField field = new NumberField(0).setPrefix(axes[i]).setStep(step);
            field.addClass(axes[i].toLowerCase(Locale.ROOT));
            fields.add(this.<Double, NumberField>bind(name, field, () -> (double) getter.get().get(axis), v -> {
                Vector3f next = getter.get().clone();
                next.set(axis, v.floatValue());
                setter.accept(next);
            }));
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
        // Many angles give the same rotation, so the ones that were entered are kept.
        Vector3f shown = new Vector3f();
        Quaternion last = new Quaternion(0, 0, 0, 0);
        return vector(name, 1, () -> {
            Quaternion q = getter.get();
            if (Math.abs(q.dot(last)) < 0.999999f) {
                float[] a = q.toAngles(null);
                shown.set(a[0], a[1], a[2]).multLocal(FastMath.RAD_TO_DEG);
                last.set(q);
            }
            return shown;
        }, v -> {
            shown.set(v);
            last.fromAngles(v.x * FastMath.DEG_TO_RAD, v.y * FastMath.DEG_TO_RAD, v.z * FastMath.DEG_TO_RAD);
            setter.accept(last.clone());
        });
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
            if (value == null) {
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
        row(name, bind(name, new Dropdown<>(options, call(o, get), Object::toString), () -> call(o, get),
                v -> call(o, set, v)));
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
