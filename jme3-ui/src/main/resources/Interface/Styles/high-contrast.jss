/*
 * More contrast for people who can't see fine differences. UiContext.setHighContrast
 * puts it on top of all other style sheets. White on black, lines around everything
 * that can be used, and yellow for what is chosen or has the focus.
 */
root {
    --background: #000000;
    --surface: #000000;
    --surface-raised: #000000;
    --surface-sunken: #000000;
    --line: #ffffff;
    --text: #ffffff;
    --text-dim: #ffffff;
    --accent: #ffe600;
    --accent-hover: #fff27a;
    --accent-pressed: #d9c400;
    --on-accent: #000000;
    --good: #5cff8a;
    --warning: #ffb84d;
    --bad: #ff8a80;
    /* What is chosen, behind white text. */
    --chosen: #0047c2;
    /* What the pointer is at. */
    --pointed: #333333;
    --off: #a8a8a8;
    --focus: 0 0 0 2px #000000, 0 0 0 5px var(--accent);
    --focus-inside: inset 0 0 0 3px var(--accent);

    color: var(--text);
    selection-color: var(--chosen);
    series-colors: #5cc8ff, #ff9d5c, #4dffc3, #ffe600, #ff8fc7, #7dff7a, #c9b8ff, #ff8a80;
    syntax-colors: #e3b8ff, #8ae9ff, #a9c7ff, #bdff8f, #ffc48f, #d0d0d0, #ffe600;
    grid-color: #6b6b6b;
}

/* -------------------------------------------------------- choices and values */

button {
    border-color: var(--line);
    &:hover { background: var(--pointed); border-color: var(--line); }
    &:pressed { background: var(--chosen); }
    &:checked { background: var(--accent); color: var(--on-accent); }
    &:focus-visible { box-shadow: var(--focus); }
    &:disabled { opacity: 1; color: var(--off); border-color: var(--off); background: transparent; }
    &.primary { border-color: var(--accent); }
    &.danger { color: #000000; &:hover, &:pressed { background: #ffd0cb; } }
    &.quiet:hover, &.quiet:pressed { background: var(--pointed); }
    &.quiet:checked { background: var(--accent); }
    &.primary:disabled, &.danger:disabled, &.quiet:disabled, &:checked:disabled, &.quiet:checked:disabled { color: var(--off); border-color: var(--off); background: transparent; }
}
checkbox:disabled, switch:disabled, radio:disabled { opacity: 1; color: var(--off); }
checkbox mark, radio mark { border-color: var(--line); }
checkbox:focus-visible mark, radio:focus-visible mark, switch:focus-visible track { box-shadow: var(--focus); }
radio-group.segmented {
    & radio:checked { background: var(--accent); color: var(--on-accent); box-shadow: none; }
    & radio:focus-visible { box-shadow: var(--focus); }
}
switch track { background: #000000; box-shadow: 0 0 0 1.5px var(--line); }
switch:hover track { background: var(--pointed); }
switch:checked track { background: var(--accent); }
switch:checked knob { background: #000000; }
slider track, range-slider track, progress { background: #6b6b6b; }
slider:focus-visible thumb, range-slider thumb:focus-visible { box-shadow: 0 0 0 4px var(--accent); }
slider:hover thumb, range-slider thumb:hover { box-shadow: 0 0 0 2px var(--accent); }
slider:disabled, range-slider:disabled { opacity: 1; }
slider:disabled range, range-slider:disabled range, slider:disabled thumb, range-slider:disabled thumb { background: var(--off); }

/* ---------------------------------------------------------------------- text */

text-field, text-area, number-field, dropdown, tag-field, date-field, time-field, asset-field, color-button, key-field {
    &:hover { border-color: var(--accent); }
    &:disabled { opacity: 1; color: var(--off); border-color: var(--off); }
}
text-field:focus, text-area:focus, code-editor:focus, number-field:focus, number-field:focus-within, dropdown:focus-visible,
tag-field:focus-within, date-field:focus, date-field:open, time-field:focus, asset-field:focus-visible,
color-button:focus-visible, key-field:focus-visible, key-field:listening { border-color: var(--accent); box-shadow: var(--focus); }
number-field text-field:focus, tag-field text-field:focus { box-shadow: none; }
text-field:invalid, text-area:invalid, number-field:invalid { border-color: var(--bad); }
.problem { background: #000000; border-color: var(--bad); }
.placeholder { color: #d0d0d0; }
asset-field:empty, key-field:empty { color: #d0d0d0; }
number-field.x .prefix { color: #ff9d95; }
number-field.y .prefix { color: #8dff7e; }
number-field.z .prefix { color: #9cc4ff; }
tag { background: #000000; border: 1px var(--line); &:hover { background: var(--pointed); } }
tag-close:hover, date-button:hover, tab-close:hover { background: var(--accent); color: var(--on-accent); }
code-editor line-numbers { color: #d0d0d0; background: transparent; }
rich-text .code { background: #333333; }
link { text-decoration: underline; color: var(--accent);
    &:focus-visible { background: var(--accent); color: var(--on-accent); }
}
calendar-day:disabled, calendar-cell:disabled { opacity: 1; color: var(--off); text-decoration: line-through; }
calendar-title:hover, calendar-arrow:hover { background: var(--pointed); }

/* ---------------------------------------------------------- menus and lists */

scroll-bar { & thumb { background: #b0b0b0; } &:hover thumb, &:dragging thumb { background: var(--accent); } }
popup, drag-label, tooltip, chart-tip, window, notification, graph-node { background: #000000; border-color: var(--line); }
menu separator { background: var(--line); }
menu-item:disabled, option:disabled { color: var(--off); }
menu-item:focus .shortcut, menu-item:open .shortcut { color: var(--on-accent); }
menu-bar menu-title:hover, menu-bar menu-title:open { background: var(--chosen); }
menu-bar menu-title:focus-visible { box-shadow: var(--focus); }
list-view:focus-visible { border-color: var(--accent); box-shadow: var(--focus-inside); }
list-row, track { &:hover { background: var(--pointed); } }
list-row:selected, list-view:focus list-row:selected, list-row:drop, track:selected { background: var(--chosen); }
table {
    & list-row:odd { background: #141414; }
    & list-row:hover { background: var(--pointed); }
    & list-row:selected { background: var(--chosen); }
}
table-cell.pinned { background: #000000; }
table list-row:hover table-cell.pinned { background: var(--pointed); }
table list-row:selected table-cell.pinned, table list-view:focus list-row:selected table-cell.pinned { background: var(--chosen); }
table-title:dragging { color: var(--on-accent); }
table-group { background: #1f1f1f; &:hover { background: var(--pointed); } &:focus-visible { box-shadow: var(--focus-inside); } }

/* ----------------------------------------------------------- panes and tools */

split-pane > divider { background: #8a8a8a; }
tab { &:selected { background: var(--chosen); } &:focus-visible { box-shadow: var(--focus-inside); } }
tab-header { border-width: 0 0 1px 0; border-color: var(--line); }
window-title { background: #1f1f1f; }
section-title { background: #1f1f1f; &:hover { background: var(--pointed); } &:focus-visible { box-shadow: var(--focus-inside); } }
tool-bar > button:checked { background: var(--accent); color: var(--on-accent); }
timeline-tools button:checked { color: var(--accent); }
legend-item:off { opacity: 1; color: var(--off); text-decoration: line-through; }
node-graph, curve-editor, timeline { background: #000000; }
node-graph:focus-visible, curve-editor:focus-visible, timeline:focus-visible { box-shadow: var(--focus-inside); }
graph-node:selected { border-color: var(--accent); box-shadow: 0 0 0 2px var(--accent); }
node-title, frame-title { background: #1f1f1f; }

/* ------------------------------------------------------------------- games */

item-slot { border-color: var(--line); &:hover { border-color: var(--accent); } &:focus-visible { box-shadow: var(--focus); } }
subtitle { background: #000000; }
radial-menu { grid-color: #000000; }
key-cap { background: #ffffff; color: #000000; }
