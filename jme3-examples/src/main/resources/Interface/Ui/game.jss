/* The look of TestUiGame. It goes on top of the default style sheet. */
root {
    --surface: rgba(18, 14, 26, 0.82);
    --surface-raised: #35283f;
    --surface-sunken: #150f1d;
    --line: #6b5138;
    --text: #f3e6cf;
    --text-dim: #b7a68c;
    --accent: #f0a63c;
    --accent-hover: #ffbd5c;
    --accent-pressed: #cf8420;
    --on-accent: #24140a;
    --radius: 14px;
}

.name { font: "Interface/Fonts/Inter/Inter-Bold.ttf"; }

#hud { flex: 1; justify-content: space-between; padding: 24px; pointer-events: none; }
#hud .top { flex-direction: row; justify-content: space-between; align-items: start; }

.player { flex-direction: row; align-items: center; }
.player .portrait {
    size: 76px;
    border-radius: 38px;
    align-items: center;
    justify-content: center;
    font-size: 36px;
    color: var(--accent);
    background: radial-gradient(#4c3550, #1a1222);
    border: 3px var(--accent);
    box-shadow: 0 6px 20px rgba(0, 0, 0, 0.6), 0 0 18px rgba(240, 166, 60, 0.3);
    z-index: 1;
}
.player .bars {
    width: 250px;
    margin: 0 0 0 -20px;
    padding: 10px 18px 12px 34px;
    gap: 7px;
    background: linear-gradient(90deg, rgba(18, 14, 26, 0.95), rgba(18, 14, 26, 0.55));
    border-radius: 0 18px 18px 0;
}
.player progress { height: 10px; border-radius: 5px; background: rgba(0, 0, 0, 0.55); }
.player progress bar { border-radius: 5px; background: linear-gradient(90deg, #f0a63c, #ffe08a);
    transition: width 0.3s ease-out; }
.player .health bar { background: linear-gradient(90deg, #a92f3c, #f0655d); }

.goal {
    align-items: end;
    gap: 2px;
    padding: 12px 20px;
    border-radius: 18px;
    background: var(--surface);
    text-shadow: 0 1px 3px rgba(0, 0, 0, 0.8);
}

.skills { flex-direction: row; gap: 14px; align-self: center; pointer-events: auto; }
skill {
    size: 64px;
    border-radius: 32px;
    align-items: center;
    justify-content: center;
    font-size: 28px;
    color: var(--accent);
    background: radial-gradient(#4c3550, #1a1222);
    border: 2px var(--line);
    box-shadow: 0 6px 18px rgba(0, 0, 0, 0.6);
    cursor: pointer;
    transition: scale 0.12s ease-out, border-color 0.12s ease-out, box-shadow 0.2s ease-out;
    &:hover { scale: 1.08; border-color: var(--accent); box-shadow: 0 0 22px rgba(240, 166, 60, 0.45); }
    &:pressed { scale: 0.96; }
    &:resting icon { opacity: 0.35; }
}
skill .key {
    position: absolute;
    right: -2px;
    bottom: -4px;
    size: 22px;
    line-height: 1.3;
    border-radius: 11px;
    text-align: center;
    font-size: 12px;
    color: var(--on-accent);
    background: var(--accent);
}

.console, .sign {
    background: linear-gradient(180deg, rgba(53, 40, 63, 0.94), rgba(18, 14, 26, 0.94));
    border: 1.5px var(--line);
    border-radius: 16px;
}
.console { padding: 18px 20px; gap: 14px; justify-content: center; }
.sign { align-items: center; justify-content: center; }

window { background: #1c1526; min-width: 300px; }

subtitles { bottom: 110px; }
