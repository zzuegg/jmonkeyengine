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
package com.jme3.editor;

import com.jme3.ui.UiElement;
import com.jme3.ui.editor.PropertyPanel;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Dropdown;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.RadioGroup;
import java.util.List;

/** Adds terrains, and chooses the brush that shapes them. */
final class TerrainPanel {

    /** Adds a terrain to the scene. */
    interface Adder {
        void add(int cells, float cell, TerrainShaper.Ground ground);
    }

    private final PropertyPanel panel = new PropertyPanel();
    private final SceneDocument document;
    private final TerrainBrush brush;
    private final Adder adder;
    private RadioGroup<TerrainShaper.Tool> tools = new RadioGroup<>(TerrainShaper.Tool.OFF);
    private int cells = 256;
    private double cell = 1;
    private TerrainShaper.Ground ground = TerrainShaper.Ground.HILLS;
    /** Whether the rows are for a scene with terrain, or null before the first frame. */
    private Boolean shown;

    TerrainPanel(SceneDocument document, TerrainBrush brush, Adder adder) {
        this.document = document;
        this.brush = brush;
        this.adder = adder;
    }

    PropertyPanel getPanel() {
        return panel;
    }

    /** Shows the brushes only if there is something to shape. Call it once a frame. */
    void update() {
        if (tools.getValue() != brush.getTool()) {
            tools.setValue(brush.getTool());
        }
        boolean any = !document.getTerrains().isEmpty();
        if (shown != null && shown == any) {
            return;
        }
        shown = any;
        panel.clear();
        if (any) {
            panel.section("Brush");
            tools = new RadioGroup<>(brush.getTool());
            for (TerrainShaper.Tool tool : TerrainShaper.Tool.values()) {
                tools.option(tool, tool.toString());
            }
            tools.addClass("segmented").css("flex-wrap: wrap");
            tools.onChange(brush::setTool);
            panel.row("Tool", tools);
            panel.number("Radius", brush::getRadius, brush::setRadius).setRange(TerrainBrush.SMALLEST, TerrainBrush.LARGEST);
            panel.number("Strength", brush::getStrength, brush::setStrength).setRange(0, 1).setStep(0.01);
            note("Hold the left button on the terrain. Shift changes between raising and lowering, "
                    + "Ctrl and the wheel change the radius.");
        } else {
            brush.setTool(TerrainShaper.Tool.OFF);
        }
        panel.section("New terrain");
        Dropdown<Integer> squares = new Dropdown<>(List.of(64, 128, 256, 512, 1024), cells, n -> n + " x " + n);
        squares.onChange(value -> cells = value);
        panel.row("Squares", squares);
        panel.number("Size of each", () -> cell, v -> cell = v).setRange(0.01, 1000);
        panel.choice("Ground", () -> ground, value -> ground = value);
        Button add = new Button("Add");
        add.onClick(e -> adder.add(cells, (float) cell, ground));
        panel.row("", add);
    }

    private void note(String text) {
        UiElement label = new Label(text).addClass("dim").css("white-space: normal");
        panel.row("", label);
    }
}
