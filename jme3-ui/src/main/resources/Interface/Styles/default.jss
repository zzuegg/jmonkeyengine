/*
 * The default look: dark, quiet and compact. Change the variables to change the
 * colors, or put another style sheet on top to change anything else.
 */
root {
    --background: #15171c;
    --surface: #1e2128;
    --surface-raised: #282c35;
    --surface-sunken: #121419;
    --line: #363b47;
    --text: #e4e7ee;
    --text-dim: #969db0;
    --accent: #4c8dff;
    --accent-hover: #6a9fff;
    --accent-pressed: #3a75e0;
    --on-accent: #ffffff;
    --good: #3fb970;
    --warning: #e8a33d;
    --bad: #e5534b;
    --radius: 6px;
    --quick: 0.12s;

    color: var(--text);
    font-size: 14px;
    selection-color: rgba(76, 141, 255, 0.4);
    /* Checked for color blindness and contrast on dark surfaces, in this order. */
    series-colors: #338ced, #e76624, #00a888, #d28e05, #e24d8b, #0aac23, #9887ef, #eb6263;
    /* Keywords, types, functions, texts, numbers, comments, directives. */
    syntax-colors: #c792ea, #6fc3df, #82aaff, #a5d67c, #f0a36b, #7a849b, #e0b050;
    grid-color: rgba(255, 255, 255, 0.09);
}

.dim { color: var(--text-dim); }
.title { font: "Interface/Fonts/Inter/Inter-Bold.ttf"; font-size: 1.4em; }
.row { flex-direction: row; align-items: center; gap: 8px; }
.column { flex-direction: column; gap: 8px; }
.fill { flex: 1; }

.card {
    background: var(--surface);
    border: 1px var(--line);
    border-radius: 10px;
    padding: 16px;
    box-shadow: 0 10px 30px rgba(0, 0, 0, 0.45), 0 2px 6px rgba(0, 0, 0, 0.3);
}

button {
    flex-direction: row;
    align-items: center;
    justify-content: center;
    gap: 6px;
    padding: 6px 14px;
    background: var(--surface-raised);
    border: 1px var(--line);
    border-radius: var(--radius);
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    cursor: pointer;
    white-space: nowrap;
    transition: background var(--quick) ease-out, border-color var(--quick) ease-out,
                box-shadow var(--quick) ease-out, scale var(--quick) ease-out;

    &:hover { background: #333845; border-color: #4a5060; }
    &:pressed { background: #20232a; scale: 0.98; }
    &:focus-visible { box-shadow: 0 0 0 2px var(--accent); }
    &:disabled { opacity: 0.45; cursor: default; }
    &:checked { background: var(--accent); border-color: var(--accent); }

    &.primary {
        background: var(--accent);
        border-color: var(--accent);
        color: var(--on-accent);
        &:hover { background: var(--accent-hover); border-color: var(--accent-hover); }
        &:pressed { background: var(--accent-pressed); }
    }
    &.danger {
        background: var(--bad);
        border-color: var(--bad);
        color: #ffffff;
        &:hover { background: #f0655d; }
    }
    &.quiet {
        background: transparent;
        border-color: transparent;
        &:hover { background: rgba(255, 255, 255, 0.08); }
        &:pressed { background: rgba(255, 255, 255, 0.04); }
    }
}

/* ------------------------------------------------------ choices and values */

checkbox, switch, radio {
    flex-direction: row;
    align-items: center;
    align-self: start;
    gap: 8px;
    cursor: pointer;
    &:disabled { opacity: 0.45; cursor: default; }
}

checkbox mark, radio mark {
    size: 18sp;
    align-items: center;
    justify-content: center;
    background: var(--surface-sunken);
    border: 1.5px #4a5060;
    border-radius: 5px;
    transition: background var(--quick) ease-out, border-color var(--quick) ease-out,
                box-shadow var(--quick) ease-out;
}
checkbox:hover mark, radio:hover mark { border-color: var(--accent); }
checkbox:focus-visible mark, radio:focus-visible mark { box-shadow: 0 0 0 2px rgba(76, 141, 255, 0.5); }
checkbox mark icon { opacity: 0; scale: 0.5; color: var(--on-accent); font-size: 13px;
    transition: opacity var(--quick), scale var(--quick) ease-out; }
checkbox:checked mark, checkbox:mixed mark { background: var(--accent); border-color: var(--accent); }
checkbox:checked mark icon, checkbox:mixed mark icon { opacity: 1; scale: 1; }

radio mark { border-radius: 50%; }
radio mark dot { size: 8sp; border-radius: 50%; background: var(--accent); opacity: 0; scale: 0.4;
    transition: opacity var(--quick), scale var(--quick) ease-out; }
radio:checked mark { border-color: var(--accent); }
radio:checked mark dot { opacity: 1; scale: 1; }

radio-group { gap: 8px; }
radio-group.segmented {
    flex-direction: row;
    align-self: start;
    gap: 2px;
    padding: 2px;
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    & radio { padding: 4px 12px; border-radius: 4px; color: var(--text-dim);
        transition: background var(--quick) ease-out, color var(--quick) ease-out; }
    & radio mark { display: none; }
    & radio:hover { color: var(--text); }
    & radio:checked { background: var(--surface-raised); color: var(--text);
        box-shadow: 0 1px 3px rgba(0, 0, 0, 0.4); }
    & radio:focus-visible { box-shadow: 0 0 0 2px var(--accent); }
}

switch track { size: 34px 20px; padding: 3px; border-radius: 10px; background: #434958;
    transition: background 0.16s ease-out; }
switch knob { size: 14px; border-radius: 50%; background: #ffffff; box-shadow: 0 1px 3px rgba(0, 0, 0, 0.4);
    transition: translate-x 0.16s ease-out; }
switch:hover track { background: #505768; }
switch:checked track { background: var(--accent); }
switch:checked knob { translate-x: 14px; }
switch:focus-visible track { box-shadow: 0 0 0 2px rgba(76, 141, 255, 0.5); }

slider {
    cursor: pointer;
    & track { size: 4px; border-radius: 2px; background: #3a3f4c; }
    & range { border-radius: 2px; background: var(--accent); }
    & thumb { size: 16px; border-radius: 50%; background: #ffffff; box-shadow: 0 1px 4px rgba(0, 0, 0, 0.5);
        transition: box-shadow var(--quick) ease-out; }
    &:hover thumb { box-shadow: 0 1px 4px rgba(0, 0, 0, 0.5), 0 0 0 5px rgba(76, 141, 255, 0.2); }
    &:dragging thumb { box-shadow: 0 1px 4px rgba(0, 0, 0, 0.5), 0 0 0 7px rgba(76, 141, 255, 0.3); }
    &:focus-visible thumb { box-shadow: 0 0 0 3px var(--accent); }
    &:disabled { opacity: 0.45; cursor: default; }
}

range-slider {
    cursor: pointer;
    & track { size: 4px; border-radius: 2px; background: #3a3f4c; }
    & range { border-radius: 2px; background: var(--accent); }
    & thumb { size: 16px; border-radius: 50%; background: #ffffff; box-shadow: 0 1px 4px rgba(0, 0, 0, 0.5);
        transition: box-shadow var(--quick) ease-out; }
    & thumb:hover { box-shadow: 0 1px 4px rgba(0, 0, 0, 0.5), 0 0 0 5px rgba(76, 141, 255, 0.2); }
    & thumb:focus-visible { box-shadow: 0 0 0 3px var(--accent); }
    &:disabled { opacity: 0.45; cursor: default; }
}

progress { height: 8px; border-radius: 4px; overflow: hidden; background: #3a3f4c;
    & bar { border-radius: 4px; background: var(--accent); }
}

/* -------------------------------------------------------------------- text */

text-field, text-area, number-field, dropdown, tag-field {
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    transition: border-color var(--quick) ease-out, box-shadow var(--quick) ease-out;
    &:hover { border-color: #4a5060; }
    &:disabled { opacity: 0.45; }
}
text-field, text-area { cursor: text; }
text-field { padding: 6px 10px; white-space: nowrap; }
text-area { padding: 8px 4px 8px 10px; line-height: 1.15; min-height: 60px; }
text-field:focus, text-area:focus, number-field:focus-within, dropdown:focus-visible {
    border-color: var(--accent);
    box-shadow: 0 0 0 2px rgba(76, 141, 255, 0.3);
}
text-field:invalid, text-area:invalid, number-field:invalid { border-color: var(--bad); }
text-field:invalid:focus, text-area:invalid:focus { box-shadow: 0 0 0 2px rgba(229, 83, 75, 0.3); }
.problem { margin-top: 5px; margin-bottom: 5px; padding: 5px 9px; background: #4a2226; border-color: #8a3a3c; font-size: 13px; }

tag-field { flex-direction: row; flex-wrap: wrap; align-items: center; gap: 5px; padding: 5px; cursor: text;
    &:focus-within { border-color: var(--accent); box-shadow: 0 0 0 2px rgba(76, 141, 255, 0.3); }
    & text-field { flex: 1; min-width: 70px; padding: 1px 4px; border-width: 0; background: transparent; }
    & text-field:focus { box-shadow: none; }
}
tag { flex-direction: row; align-items: center; gap: 4px; padding: 1px 4px 1px 9px; border-radius: 10px; background: #353b49;
    font-size: 13px; white-space: nowrap; }
tag-close { size: 16sp; align-items: center; justify-content: center; border-radius: 50%; cursor: pointer; font-size: 11px;
    color: var(--text-dim);
    &:hover { background: rgba(255, 255, 255, 0.14); color: #ffffff; }
}

code-editor {
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    min-height: 60px;
    overflow: hidden;
    font: "Interface/Fonts/JetBrainsMono/JetBrainsMono-Regular.ttf";
    font-size: 13px;
    line-height: 1.15;
    & code { cursor: text; }
    & line-numbers { color: #596175; background: rgba(255, 255, 255, 0.025); }
    & scroll-pane { padding: 0 0 0 6px; }
}
find-bar { right: 14px; top: 6px; padding: 6px; gap: 6px; background: var(--surface-raised); border: 1px var(--line);
    border-radius: var(--radius); box-shadow: 0 8px 20px rgba(0, 0, 0, 0.45); font: "Interface/Fonts/Inter/Inter-Regular.ttf";
    line-height: 1; cursor: default;
    & button { padding: 4px 7px; }
    & button:checked { background: var(--accent); }
    & text-field { padding: 4px 8px; }
}
find-row { flex-direction: row; align-items: center; gap: 5px; }

rich-text {
    line-height: 1.2;
    & .b { font: "Interface/Fonts/Inter/Inter-Bold.ttf"; }
    & key-cap { margin: 1px 2px; }
    & .u { text-decoration: underline; }
    & .s { text-decoration: line-through; }
    & .code { font: "Interface/Fonts/JetBrainsMono/JetBrainsMono-Regular.ttf"; background: rgba(255, 255, 255, 0.09);
        border-radius: 4px; padding: 0 3px; }
}
link { color: var(--accent-hover); cursor: pointer; border-radius: 3px;
    &:hover { text-decoration: underline; }
    &:focus-visible { background: rgba(76, 141, 255, 0.35); }
}

caret { pointer-events: none; width: 2px; border-radius: 1px; background: var(--accent-hover); }
caret:off { opacity: 0; }
.placeholder { color: #6b7284; pointer-events: none; }

number-field {
    flex-direction: row;
    align-items: center;
    height: 30sp;
    cursor: ew-resize;
    & .number { flex: 1; padding: 0 8px; text-align: center; white-space: nowrap; }
    & .prefix { padding: 0 0 0 8px; color: var(--text-dim); font: "Interface/Fonts/Inter/Inter-Bold.ttf"; }
    & text-field { flex: 1; padding: 0 8px; border-width: 0; background: transparent; }
    & text-field:focus { box-shadow: none; }
    &.x .prefix { color: #ff6b6b; }
    &.y .prefix { color: #7ddc6f; }
    &.z .prefix { color: #6fa8ff; }
}

date-field, time-field {
    flex-direction: row;
    align-items: center;
    height: 30sp;
    padding: 0 7px;
    white-space: nowrap;
    cursor: text;
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    transition: border-color var(--quick) ease-out, box-shadow var(--quick) ease-out;
    &:hover { border-color: #4a5060; }
    &:disabled { opacity: 0.45; }
    &:focus, &:open { border-color: var(--accent); box-shadow: 0 0 0 2px rgba(76, 141, 255, 0.3); }
    /* As wide as the widest digits, so that nothing moves while they change. */
    & .part { padding: 2px 2px; border-radius: 4px; text-align: center; align-items: center; }
    & .short { min-width: 23sp; }
    & .long { min-width: 41sp; }
    & .part:empty { color: var(--text-dim); }
    & .part:current { background: var(--accent); color: var(--on-accent); }
    & .between { color: var(--text-dim); }
}
date-button { margin-left: auto; padding: 4px; border-radius: 4px; color: var(--text-dim); cursor: pointer;
    &:hover { background: rgba(255, 255, 255, 0.1); color: var(--text); }
}
date-field { gap: 0; }
date-time-field { flex-direction: row; align-items: center; gap: 6px; & date-field { flex: 1; } }

calendar-view { width: 252sp; padding: 6px; gap: 4px; }
calendar-head { flex-direction: row; align-items: center; }
calendar-title { flex: 1; align-items: center; padding: 5px; border-radius: 6px; cursor: pointer;
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    &:hover { background: rgba(255, 255, 255, 0.08); }
}
calendar-arrow { size: 28sp; align-items: center; justify-content: center; border-radius: 6px; cursor: pointer;
    color: var(--text-dim);
    &:hover { background: rgba(255, 255, 255, 0.08); color: var(--text); }
}
calendar-grid { display: grid; height: 210sp; gap: 2px; }
calendar-grid.days { grid-columns: 1fr 1fr 1fr 1fr 1fr 1fr 1fr; grid-rows: 1fr 1fr 1fr 1fr 1fr 1fr 1fr; }
calendar-grid.cells { grid-columns: 1fr 1fr 1fr; grid-rows: 1fr 1fr 1fr 1fr; }
calendar-weekday { align-items: center; justify-content: center; color: var(--text-dim); font-size: 12px; white-space: nowrap; }
calendar-mark { position: absolute; left: 50%; bottom: 1px; margin-left: -2px; size: 4px; border-radius: 50%;
    background: var(--accent); }
calendar-day:checked calendar-mark { background: var(--on-accent); }
calendar-day, calendar-cell { align-items: center; justify-content: center; border-radius: 6px; cursor: pointer; font-size: 14px;
    border: 1px transparent;
    &:hover { background: rgba(255, 255, 255, 0.1); }
    &:outside { color: var(--text-dim); }
    &:today { border-color: var(--text-dim); }
    &:lit { border-color: var(--accent); }
    &:checked { background: var(--accent); color: var(--on-accent); }
    &:checked:lit { border-color: #ffffff; }
    &:disabled { opacity: 0.35; cursor: default; background: transparent; }
}

/* --------------------------------------------------------------- scrolling */

scroll-pane { min-height: 0; }
scroll-bar {
    padding: 2px;
    & thumb { border-radius: 3px; background: rgba(255, 255, 255, 0.18);
        transition: background var(--quick) ease-out; }
    &:hover thumb { background: rgba(255, 255, 255, 0.32); }
    &:dragging thumb { background: rgba(255, 255, 255, 0.45); }
    &.vertical { width: 10px; }
    &.horizontal { height: 10px; }
}

/* ------------------------------------------------------------------- menus */

popup {
    background: #262a33;
    border: 1px #3f4553;
    border-radius: 8px;
    box-shadow: 0 12px 32px rgba(0, 0, 0, 0.5), 0 2px 8px rgba(0, 0, 0, 0.3);
    padding: 4px;
}
menu { min-width: 180px; }
menu-item, option {
    flex-direction: row;
    align-items: center;
    gap: 8px;
    padding: 5px 10px 5px 6px;
    border-radius: 5px;
    white-space: nowrap;
    cursor: pointer;
    &:focus, &:open, &:lit { background: var(--accent); color: var(--on-accent); }
    &:disabled { color: #6b7284; cursor: default; }
}
menu-item mark { width: 18sp; align-items: center; }
menu-item mark icon { opacity: 0; }
menu-item:checked mark icon { opacity: 1; }
menu-item .shortcut { color: var(--text-dim); margin-left: 24px; }
menu-item:focus .shortcut { color: rgba(255, 255, 255, 0.75); }
menu separator { height: 1px; margin: 4px 8px; background: #3f4553; }

menu-bar {
    flex-direction: row;
    align-items: center;
    padding: 2px 6px;
    background: var(--surface);
    & menu-title { padding: 5px 10px; border-radius: 5px; cursor: pointer; }
    & menu-title:hover, & menu-title:open { background: rgba(255, 255, 255, 0.09); }
    & menu-title:focus-visible { box-shadow: 0 0 0 2px var(--accent); }
}

dropdown {
    flex-direction: row;
    align-items: center;
    gap: 8px;
    padding: 6px 8px 6px 10px;
    white-space: nowrap;
    cursor: pointer;
    & icon { color: var(--text-dim); transition: rotate 0.16s ease-out; }
    &:open icon { rotate: 180deg; }
    &:open { border-color: var(--accent); }
}
.dropdown-list { margin-top: 4px; margin-bottom: 4px; }
.dropdown-list scroll-pane { max-height: 260sp; }
.dropdown-list text-field { margin-bottom: 4px; }
option { padding: 6px 10px; }
option:checked { font: "Interface/Fonts/Inter/Inter-Bold.ttf"; }

drag-label {
    flex-direction: row;
    align-items: center;
    gap: 6px;
    padding: 4px 10px;
    background: rgba(13, 15, 19, 0.92);
    border: 1px #3f4553;
    border-radius: 6px;
    box-shadow: 0 6px 18px rgba(0, 0, 0, 0.45);
    font-size: 13px;
    white-space: nowrap;
    opacity: 0.75;
    &:accepted { opacity: 1; border-color: var(--accent); }
}

tooltip {
    padding: 5px 9px;
    max-width: 280sp;
    background: #0d0f13;
    border: 1px #3f4553;
    border-radius: 6px;
    font-size: 13px;
}

/* -------------------------------------------------- lists, trees and tables */

list-view {
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    &:focus-visible { border-color: var(--accent); }
}
list-row {
    flex-direction: row;
    align-items: center;
    padding: 0 8px;
    white-space: nowrap;
    cursor: pointer;
    & > * { flex: 1; }
    &:hover { background: rgba(255, 255, 255, 0.05); }
    &:selected { background: rgba(76, 141, 255, 0.28); }
    &:drop { background: rgba(76, 141, 255, 0.45); }
}
list-view:focus list-row:selected { background: rgba(76, 141, 255, 0.45); }

tree-view list-row { padding: 0 8px 0 4px; }
tree-item {
    flex-direction: row;
    align-items: center;
    gap: 5px;
    align-self: stretch;
    & .arrow { color: var(--text-dim); transition: rotate var(--quick) ease-out; }
    & .arrow:expanded { rotate: 90deg; }
    & .arrow:leaf { opacity: 0; }
    & .symbol { color: var(--text-dim); }
    &:into { border-radius: 4px; box-shadow: 0 0 0 1.5px var(--accent); }
    &:above { box-shadow: 0 -2px 0 var(--accent); }
    &:below { box-shadow: 0 2px 0 var(--accent); }
}

table {
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    overflow: hidden;
    & list-view { background: transparent; border-width: 0; border-radius: 0; }
    & list-row { padding: 0; align-items: stretch; }
    & list-row:odd { background: rgba(255, 255, 255, 0.02); }
    & list-row:hover { background: rgba(255, 255, 255, 0.05); }
    & list-row:selected { background: rgba(76, 141, 255, 0.28); }
}
table-head-view { background: var(--surface); border-width: 0 0 1px 0; border-color: var(--line); }
table-title {
    flex-direction: row;
    align-items: center;
    gap: 4px;
    padding: 5px 8px;
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    color: var(--text-dim);
    white-space: nowrap;
    cursor: pointer;
    &:hover { color: var(--text); }
}
table-grip { position: absolute; right: 0; top: 0; bottom: 0; width: 7px; pointer-events: all;
    border-width: 0 1px 0 0; border-color: var(--line); cursor: ew-resize;
    &:hover { border-color: var(--accent); border-right-width: 2px; }
}
list-heading { z-index: 2; flex-direction: row; align-items: stretch; & > * { flex: 1; } }
table-group { flex-direction: row; align-items: center; gap: 6px; padding: 0 8px; background: #20242c; cursor: pointer;
    border-width: 0 0 1px 0; border-color: var(--line); white-space: nowrap;
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    & .arrow { color: var(--text-dim); transition: rotate var(--quick) ease-out; }
    & .arrow:expanded { rotate: 90deg; }
    &:hover { background: #292e38; }
    &:focus-visible { box-shadow: inset 0 0 0 1px var(--accent); }
}
table-cell { padding: 0 8px; justify-content: center; text-overflow: ellipsis; overflow: hidden; }
table-cell > text-field { position: absolute; inset: 0; padding: 0 7px; border-radius: 0;
    justify-content: center; }
/* What scrolls below them must not shine through. */
table-cell.pinned { z-index: 1; background: #16181d; border-width: 0 1px 0 0; border-color: var(--line); }
table-title.pinned { z-index: 1; background: var(--surface); }
table list-row:hover table-cell.pinned { background: #1e2025; }
table list-row:selected table-cell.pinned { background: #223659; }
table list-view:focus list-row:selected table-cell.pinned { background: #2c4a80; }
table-title:dragging { background: var(--accent); color: var(--text); }

/* ------------------------------------------------ panes, tabs and windows */

split-pane > divider { background: var(--background); transition: background var(--quick) ease-out;
    &:hover, &:dragging { background: var(--accent); }
}
split-pane.horizontal > divider { width: 4px; cursor: ew-resize; }
split-pane.vertical > divider { height: 4px; cursor: ns-resize; }

tab-pane { background: var(--surface); border-radius: var(--radius); overflow: hidden; min-height: 0; }
tab-header { flex-direction: row; background: var(--surface-sunken); min-height: 30sp;
    & > button { padding: 4px 8px; border-radius: 0; }
}
tab-bar { flex-direction: row; flex: 1; min-width: 0; overflow: hidden; & > tab { flex-shrink: 0; } }
tab {
    flex-direction: row;
    align-items: center;
    gap: 6px;
    padding: 6px 12px;
    color: var(--text-dim);
    white-space: nowrap;
    cursor: pointer;
    transition: color var(--quick) ease-out;
    border-width: 2px 0 0 0;
    border-color: transparent;
    &:hover { color: var(--text); }
    &:selected { color: var(--text); background: var(--surface); border-color: var(--accent); }
    &:focus-visible { box-shadow: inset 0 0 0 2px var(--accent); }
    &:drop { background: rgba(76, 141, 255, 0.3); }
}
tab-close { border-radius: 4px; font-size: 12px; color: var(--text-dim); margin: 0 -6px 0 0;
    &:hover { background: rgba(255, 255, 255, 0.12); color: var(--text); }
}
tab-page { flex: 1; min-height: 0; & > * { flex: 1; } }

window {
    background: var(--surface);
    border: 1px #3f4553;
    border-radius: 10px;
    box-shadow: 0 16px 48px rgba(0, 0, 0, 0.55), 0 2px 8px rgba(0, 0, 0, 0.35);
}
window-title {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
    padding: 6px 6px 6px 14px;
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    background: rgba(255, 255, 255, 0.03);
    border-width: 0 0 1px 0;
    border-color: var(--line);
    border-radius: 10px 10px 0 0;
    cursor: move;
    & button { padding: 4px; }
}
window-content { flex: 1; min-height: 0; padding: 14px; gap: 10px; }
window-edge { pointer-events: all; }
shade { background: rgba(8, 9, 12, 0.6); }

/* ------------------------------------------------------------------ colors */

color-picker { width: 220sp; padding: 8px; gap: 12px; }
color-field { height: 140px; border-radius: 6px; cursor: crosshair; }
color-hue, color-alpha { height: 12px; margin: 0 2px; border-radius: 6px; cursor: pointer; }
color-button {
    height: 30sp;
    min-width: 60px;
    padding: 4px;
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    cursor: pointer;
    &:hover { border-color: #4a5060; }
    &:focus-visible, &:open { border-color: var(--accent); }
    & swatch { flex: 1; width: auto; height: auto; border-radius: 3px; }
}

/* ------------------------------------------------------------------ charts */

chart { min-height: 60px; }
chart-legend { flex-direction: row; flex-wrap: wrap; gap: 4px 16px; }
legend-gap { flex: 1; }
legend-item {
    flex-direction: row;
    align-items: center;
    gap: 7px;
    font-size: 13px;
    white-space: nowrap;
    color: var(--text-dim);
    cursor: pointer;
    &:hover { color: var(--text); }
    &:off { opacity: 0.4; }
    & .value { color: var(--text); }
}
swatch { size: 12px; }
chart-tip {
    min-width: 130px;
    padding: 7px 10px;
    gap: 3px;
    background: rgba(13, 15, 19, 0.94);
    border: 1px #3f4553;
    border-radius: 6px;
    box-shadow: 0 6px 18px rgba(0, 0, 0, 0.45);
    font-size: 13px;
    white-space: nowrap;
    z-index: 5;
    & .value { font: "Interface/Fonts/Inter/Inter-Medium.ttf"; margin-left: 12px; }
}
tip-row { flex-direction: row; align-items: center; gap: 7px; }

pie-chart { flex-direction: row; align-items: center; gap: 20px;
    & pie { size: 150px; align-items: center; justify-content: center; }
    & pie-legend { gap: 6px; min-width: 120sp; }
}

heat-map { min-height: 60px; selection-color: #5aa2ff; grid-color: #1d2735; }
flame-graph { min-height: 60px; font-size: 13px; }
profile { padding: 10px; gap: 10px; }
profile-tools { flex-direction: row; align-items: center; gap: 14px; }
performance { gap: 12px;
    & chart { height: 150px; }
}
stat-tiles { flex-direction: row; flex-wrap: wrap; gap: 10px 22px; }
stat-tile { gap: 1px; min-width: 70px; white-space: nowrap; font-size: 12px;
    & .value { font: "Interface/Fonts/Inter/Inter-Bold.ttf"; font-size: 19px; }
}

/* ----------------------------------------------------------------- editors */

property-panel { padding: 0 0 12px 0; }
section-title {
    flex-direction: row;
    align-items: center;
    gap: 5px;
    padding: 6px 8px;
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    background: rgba(255, 255, 255, 0.035);
    border-width: 1px 0 0 0;
    border-color: var(--line);
    cursor: pointer;
    &:hover { background: rgba(255, 255, 255, 0.07); }
    &:focus-visible { box-shadow: inset 0 0 0 2px var(--accent); }
    & icon { color: var(--text-dim); }
}
section-body { padding: 8px 10px 10px 12px; gap: 6px; }
property {
    flex-direction: row;
    align-items: center;
    gap: 8px;
    min-height: 26sp;
    font-size: 13px;
    & .name { width: 34%; flex-shrink: 0; color: var(--text-dim); white-space: nowrap; text-overflow: ellipsis; }
    & .editor { flex: 1; min-width: 0; }
    & number-field, & color-button, & date-field, & time-field { height: 26sp; }
    & text-field { padding: 4px 8px; }
    & dropdown { padding: 4px 6px 4px 8px; }
    & checkbox.editor, & switch.editor { flex: none; align-self: center; }
}
vector-field { flex-direction: row; gap: 4px;
    & number-field { flex: 1; min-width: 0; }
    & .prefix { padding: 0 0 0 6px; }
    & .number { padding: 0 4px; }
}

dock-preview { z-index: 10; background: rgba(76, 141, 255, 0.25); border: 2px var(--accent); border-radius: 4px; }

node-graph { background: #14161a; grid-color: rgba(255, 255, 255, 0.09); }
graph-node {
    min-width: 130sp;
    background: rgba(34, 38, 47, 0.97);
    border: 1px #3f4553;
    border-radius: 8px;
    box-shadow: 0 6px 18px rgba(0, 0, 0, 0.45);
    font-size: 13px;
    cursor: move;
    &:hover { border-color: #5a6274; }
    &:selected { border-color: var(--accent); box-shadow: 0 6px 18px rgba(0, 0, 0, 0.45), 0 0 0 1px var(--accent); }
}
node-title {
    padding: 6px 12px;
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    background: rgba(255, 255, 255, 0.05);
    border-radius: 7px 7px 0 0;
}
node-ports { padding: 6px 0; }
port {
    flex-direction: row;
    align-items: center;
    gap: 7px;
    padding: 3px 0;
    color: var(--text-dim);
    &.output { flex-direction: row-reverse; }
    &:drop { color: var(--text); background: rgba(255, 255, 255, 0.08); }
}
socket { size: 11px; margin: 0 -6px; cursor: crosshair; transition: scale var(--quick) ease-out;
    &:hover { scale: 1.35; }
}
port:drop socket { scale: 1.35; }
graph-frame { background: rgba(120, 140, 180, 0.13); border: 1px rgba(150, 170, 210, 0.35); border-radius: 8px;
    &:selected { border-color: var(--accent); }
}
frame-title { padding: 4px 10px; min-height: 27sp; font-size: 13px; background: rgba(120, 140, 180, 0.2); border-radius: 8px 8px 0 0; cursor: move; pointer-events: all;
    & text-field { padding: 0 4px; align-self: start; min-width: 140sp; }
}
graph-overview { right: 10px; bottom: 10px; size: 130px 84px; background: rgba(12, 14, 18, 0.85); border: 1px var(--line); border-radius: 6px; cursor: pointer; }
selection-box { background: rgba(76, 141, 255, 0.14); border: 1px var(--accent); }

scene-selector { color: #ffb454; }
gizmo { cursor: grab; }
view-gizmo { position: absolute; right: 12px; top: 12px; size: 84px; border-radius: 50%; cursor: pointer;
    transition: background 0.12s ease-out;
    &:hover { background: rgba(255, 255, 255, 0.08); }
}

/* ------------------------------------------------------------------ assets */

asset-browser { min-height: 0; background: var(--surface);
    & tree-view { background: var(--surface-sunken); }
    & list-view { border-width: 0; border-radius: 0; }
}
asset-tools {
    flex-direction: row;
    align-items: center;
    gap: 6px;
    padding: 5px 8px;
    & text-field { width: 180sp; padding: 4px 8px; font-size: 13px; }
    & slider { width: 90px; }
    & button { padding: 4px 6px; }
}
asset-path { flex: 1; min-width: 0; flex-direction: row; align-items: center; overflow: hidden; font-size: 13px;
    & icon { color: var(--text-dim); font-size: 11px; }
}
.asset-status { padding: 4px 10px; font-size: 12px; color: var(--text-dim); }
.tiles list-row { padding: 4px; border-radius: 6px; }
asset-tile { align-self: stretch; align-items: center; gap: 4px; min-width: 0; font-size: 12px;
    & asset-preview { flex: 1; align-self: stretch; min-height: 0; }
    & label { max-width: 100%; text-overflow: ellipsis; }
}
asset-preview { align-items: center; justify-content: center; border-radius: 5px;
    & icon { font-size: 30px; color: var(--text-dim); }
}
asset-field {
    flex-direction: row;
    align-items: center;
    gap: 6px;
    height: 30sp;
    padding: 2px 3px 2px 6px;
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    white-space: nowrap;
    cursor: pointer;
    &:hover { border-color: #4a5060; }
    &:focus-visible, &:open, &:drop { border-color: var(--accent); box-shadow: 0 0 0 2px rgba(76, 141, 255, 0.3); }
    &:empty { color: #6b7284; }
    & asset-preview { size: 22sp; border-radius: 3px; }
    & asset-preview icon { font-size: 14px; }
    & button { padding: 3px; font-size: 11px; color: var(--text-dim); }
    & label { text-overflow: ellipsis; min-width: 0; }
}
property asset-field { height: 28sp; }
.asset-popup { padding: 0; margin: 4px 0; & asset-browser { size: 620px 380px; border-radius: 7px; } }
asset-path button { flex-shrink: 0; }

/* --------------------------------------------------------- curves and times */

curve-editor { background: #14161a; min-height: 80px; grid-color: rgba(255, 255, 255, 0.07);
    &:focus-visible { box-shadow: inset 0 0 0 1px var(--accent); }
}
timeline { background: #14161a; min-height: 0; grid-color: rgba(255, 255, 255, 0.07); }
timeline-tools {
    flex-direction: row;
    align-items: center;
    gap: 2px;
    padding: 4px 6px;
    background: var(--surface);
    border-width: 0 0 1px 0;
    border-color: var(--line);
    & button { padding: 5px 7px; min-width: 0; }
    & button:checked { background: transparent; border-color: transparent; color: var(--accent-hover); }
    & > label { min-width: 72sp; padding: 0 8px; font: "Interface/Fonts/Inter/Inter-Medium.ttf"; }
}
track-list { width: 170sp; flex-shrink: 0; padding: 26sp 0 0 0; background: var(--surface);
    border-width: 0 1px 0 0; border-color: var(--line); }
track { flex-direction: row; align-items: center; gap: 8px; padding: 0 10px; font-size: 13px; white-space: nowrap;
    cursor: pointer;
    &:hover { background: rgba(255, 255, 255, 0.05); }
    &:selected { background: rgba(76, 141, 255, 0.28); }
}
track-color { size: 8px; border-radius: 50%; }
gradient-editor { width: 240px; gap: 8px; }
gradient-bar { height: 46px; cursor: pointer; }

/* ------------------------------------------------- dialogs and tool bars */

menu-item mark icon.symbol { opacity: 0.8; }
message-icon { font-size: 26px; flex-shrink: 0; color: var(--accent-hover);
    &.success { color: var(--good); }
    &.warning { color: var(--warning); }
    &.error { color: var(--bad); }
}
message-box { width: 420sp; max-width: 100%;
    & window-content { padding: 18px 18px 14px 18px; gap: 18px; }
}
message-row { flex-direction: row; gap: 14px; }
message-content { flex: 1; min-width: 0; gap: 10px; padding: 5px 0 0 0; }
dialog-buttons { flex-direction: row; justify-content: end; gap: 8px;
    & button { min-width: 84sp; }
}
file-dialog { size: 760px 480px; }
file-tools, file-choice { flex-direction: row; gap: 6px; align-items: center;
    & > text-field { flex: 1; min-width: 0; }
}
file-body { flex: 1; min-height: 0; flex-direction: row; gap: 10px;
    & > table { flex: 1; min-width: 0; }
    & > places { width: 140sp; gap: 1px; }
    & > places button { justify-content: start; padding: 5px 8px; font: "Interface/Fonts/Inter/Inter-Regular.ttf"; }
}
file-name { flex-direction: row; gap: 8px; align-items: center; white-space: nowrap;
    & icon { color: var(--text-dim); }
}
file-dialog .problem { color: var(--bad); }

tool-bar {
    flex-direction: row;
    align-items: center;
    gap: 2px;
    padding: 4px 6px;
    background: var(--surface);
    overflow: hidden;
    & > * { flex-shrink: 0; }
    & > button { padding: 6px 8px; }
    & > button:checked { background: rgba(76, 141, 255, 0.28); border-color: transparent; }
    & > separator { width: 1px; height: 18px; margin: 0 5px; background: var(--line); }
    & > space { flex: 1; }
}
status-bar {
    flex-direction: row;
    align-items: center;
    gap: 14px;
    padding: 3px 10px;
    min-height: 24sp;
    font-size: 12px;
    color: var(--text-dim);
    white-space: nowrap;
    background: var(--surface);
    & progress { width: 120px; height: 6px; }
}
notifications { right: 16px; bottom: 16px; width: 330sp; max-width: 90%; gap: 8px; z-index: 800; }
notification {
    flex-direction: row;
    gap: 10px;
    padding: 10px 8px 12px 12px;
    background: #262a33;
    border: 1px #3f4553;
    border-radius: 8px;
    box-shadow: 0 10px 28px rgba(0, 0, 0, 0.5);
    opacity: 0;
    translate: 30px 0;
    transition: opacity 0.18s ease-out, translate 0.18s ease-out;
    &:shown { opacity: 1; translate: 0 0; }
    & message-icon { font-size: 19px; align-self: start; }
    & > button { padding: 3px; align-self: start; }
}
notification-text { flex: 1; min-width: 0; gap: 6px; font-size: 13px;
    & .notification-title { font: "Interface/Fonts/Inter/Inter-Medium.ttf"; font-size: 14px; }
    & button { align-self: start; padding: 3px 10px; }
    & .message { color: var(--text-dim); }
}
dock-window { z-index: 5; border-radius: 8px;
    & window-content { padding: 0; }
    & window-title { padding: 2px 3px 2px 12px; font-size: 13px; }
}

/* ------------------------------------------------------------------ games */

radial-menu { size: 340px; align-items: center; justify-content: center; z-index: 850;
    grid-color: rgba(16, 18, 24, 0.82); selection-color: var(--accent);
    & > .text { max-width: 120sp; text-align: center; font: "Interface/Fonts/Inter/Inter-Medium.ttf"; }
}
radial-option { font-size: 24px; color: var(--text-dim);
    &:selected { color: var(--on-accent); }
}
item-grid { gap: 5px; align-self: start; }
item-slot {
    size: 52px;
    align-items: center;
    justify-content: center;
    font-size: 22px;
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    transition: border-color var(--quick) ease-out, background var(--quick) ease-out;
    &:hover { border-color: #5a6274; }
    &:drop { border-color: var(--accent); background: rgba(76, 141, 255, 0.2); }
    &:focus-visible { box-shadow: 0 0 0 2px var(--accent); }
    &:held > * { opacity: 0.3; }
}
key-field {
    align-items: center;
    justify-content: center;
    min-width: 150sp;
    padding: 6px 10px;
    white-space: nowrap;
    background: var(--surface-sunken);
    border: 1px var(--line);
    border-radius: var(--radius);
    cursor: pointer;
    &:hover { border-color: #4a5060; }
    &:empty { color: var(--text-dim); }
    &:focus-visible, &:listening { border-color: var(--accent); box-shadow: 0 0 0 2px rgba(76, 141, 255, 0.3); }
    &:listening { color: var(--accent-hover); }
}
key-cap {
    align-items: center;
    align-self: center;
    min-width: 24sp;
    padding: 2px 6px;
    font-size: 12px;
    white-space: nowrap;
    font: "Interface/Fonts/Inter/Inter-Medium.ttf";
    color: #14161b;
    background: #e8eaf0;
    border-radius: 5px;
    box-shadow: 0 2px 0 #9aa0b0;
}
marker-arrow { color: var(--accent-hover); font-size: 18px; }
subtitles { left: 15%; right: 15%; bottom: 7%; gap: 4px; align-items: center; }
subtitle {
    flex-direction: row;
    gap: 8px;
    padding: 5px 12px;
    font-size: 18px;
    line-height: 1.2;
    background: rgba(8, 9, 12, 0.72);
    border-radius: 6px;
    & .speaker { color: var(--warning); font: "Interface/Fonts/Inter/Inter-Medium.ttf"; white-space: nowrap; flex-shrink: 0; }
}
minimap { size: 180px; border: 2px var(--line); border-radius: 50%; background: var(--surface-sunken); }
screen-keyboard { gap: 6px; padding: 10px; align-self: center; background: var(--surface); border-radius: 10px;
    & key-row { flex-direction: row; gap: 6px; justify-content: center; }
    & button { min-width: 44sp; height: 42sp; padding: 0 6px; font-size: 16px; }
    & button.wide { min-width: 70sp; }
    & button.space { flex: 1; }
}
