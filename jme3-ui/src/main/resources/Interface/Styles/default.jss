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
