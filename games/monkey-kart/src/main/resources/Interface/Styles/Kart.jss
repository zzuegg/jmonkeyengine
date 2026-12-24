/* The look of the menus. It goes on top of the default style sheet of the toolkit. */
root {
    --surface: rgba(18, 32, 22, 0.93);
    --surface-raised: #2f4a30;
    --surface-sunken: rgba(8, 16, 10, 0.6);
    --line: #56754a;
    --text: #fff5db;
    --text-dim: #c9d2ae;
    --accent: #ffc83d;
    --accent-hover: #ffd96e;
    --accent-pressed: #e0a41c;
    --on-accent: #3a1c06;
    --hover: #3d5f3c;
    --press: #26401f;
    --edge: #fff0b8;
    --special: #ffb14a;
    /* What was chosen, while the focus is somewhere else. Only the focus is yellow. */
    --chosen: #3f8f86;
    --chosen-edge: #a6efe2;
    --mine: rgba(255, 200, 61, 0.22);
    /* The teams of a heist. */
    --ours: #4dedda;
    --theirs: #ff8576;
    --radius: 16px;

    font: "Interface/Fonts/LilitaOne-Regular.ttf";
    font-size: 20px;
}

button {
    font: "Interface/Fonts/LilitaOne-Regular.ttf";
    font-size: 24px;
    padding: 12px 26px;
    border: 3px var(--line);
    box-shadow: 0 4px 0 rgba(0, 0, 0, 0.4);
    &:hover { background: var(--hover); border-color: var(--accent); }
    &:pressed { background: var(--press); }
    &:focus-visible { background: var(--accent); color: var(--on-accent); border-color: var(--edge); scale: 1.05; box-shadow: 0 0 0 3px rgba(255, 200, 61, 0.45), 0 6px 18px rgba(0, 0, 0, 0.45); }
    &.primary { background: var(--surface-raised); color: var(--text); border-color: var(--accent);
        &:hover { background: var(--hover); }
        &:focus-visible { background: var(--accent); color: var(--on-accent); border-color: var(--edge); } }
}

#screen .page { position: absolute; left: 0; top: 0; right: 0; bottom: 0; padding: 40px 56px; pointer-events: none; }
.page button, .page slider, .page .panel { pointer-events: auto; }

.panel {
    background: var(--surface);
    border: 3px var(--line);
    border-radius: 24px;
    padding: 18px 26px;
    gap: 11px;
    box-shadow: 0 12px 36px rgba(0, 0, 0, 0.45);
}
.shade { background: rgba(6, 12, 8, 0.45); align-items: center; justify-content: center; }
.heading { font-size: 40px; color: var(--accent); text-outline-width: 2; text-outline-color: #3a1c06;
    text-shadow: 0 4px 0 rgba(30, 12, 2, 0.75); }
.small { font-size: 17px; color: var(--text-dim); }
.wrap { white-space: normal; }

/* ------------------------------------------------------------------ title */
.title-page { justify-content: space-between; }
.logo { font-size: 112px; line-height: 0.86; color: var(--accent); letter-spacing: 0;
    text-outline-width: 5; text-outline-color: #4a1d05; text-shadow: 0 9px 0 rgba(48, 18, 3, 0.85); }
.logo.second { color: #ff7a2e; margin: 0 0 0 74px; }
.large .logo { font-size: 72px; }
.choices { gap: 9px; width: 330sp; }
.choices button { font-size: 27px; padding: 9px 24px; justify-content: start; }
.large .choices button { padding: 6px 24px; }
.choices .less { gap: 9px; margin: 8px 0 0 0; }
.choices .less button { font-size: 20px; padding: 6px 16px; }

/* ---------------------------------------------------------------- drivers */
.drivers { grid-columns: 118px 118px 118px; gap: 12px; }
button.driver { flex-direction: column; padding: 5px 5px 7px; gap: 3px; font-size: 16px; border-radius: 18px;
    &:checked { background: var(--chosen); border-color: var(--chosen-edge); }
    &:focus-visible { background: var(--accent); border-color: var(--edge); color: var(--on-accent); } }
.portrait { size: 102px 92px; border-radius: 12px; image-fit: cover; }
.stat { flex-direction: row; align-items: center; gap: 12px; }
.stat label { width: 120sp; }
.stat progress { width: 210px; height: 14px; border-radius: 7px; background: var(--surface-sunken); }
.stat progress bar { border-radius: 7px; background: linear-gradient(90deg, #ff8a2e, #ffd84f); transition: width 0.25s ease-out; }
.ability { color: var(--special); font-size: 26px; }

/* ----------------------------------------------------------------- tracks */
.tracks { gap: 10px; width: 330sp; }
.tracks button { justify-content: start; &:checked { background: var(--chosen); border-color: var(--chosen-edge); }
    &:focus-visible { background: var(--accent); color: var(--on-accent); border-color: var(--edge); } }
track-map { size: 230px 190px; }
.record { flex-direction: row; justify-content: space-between; gap: 30px; }
.segments { flex-direction: row; gap: 8px; }
.segments button { font-size: 20px; padding: 8px 16px; &:checked { background: var(--chosen); border-color: var(--chosen-edge); }
    &:focus-visible { background: var(--accent); color: var(--on-accent); border-color: var(--edge); } }

/* ---------------------------------------------------------------- results */
.line { flex-direction: row; gap: 18px; width: 520sp; padding: 6px 14px; border-radius: 12px; font-size: 25px; }
.line .small { white-space: nowrap; }
.line .rank { width: 36sp; text-align: end; }
.line .name { flex: 1; }
.line.player { background: var(--mine); color: var(--accent); }

.large .line { padding: 3px 14px; }
.line.ours { color: var(--ours); font-size: 28px; }
.line.theirs { color: var(--theirs); font-size: 28px; margin: 8px 0 0 0; }

.narrow .line { width: 400sp; font-size: 22px; padding: 3px 10px; }
.narrow .wrap { width: 400sp; }

switch { padding: 4px 10px; border-radius: 10px; &:focus-visible { background: var(--mine); color: var(--accent); } }
slider { padding: 4px 10px; border-radius: 10px;
    &:focus-visible { background: var(--mine); box-shadow: 0 0 0 2px var(--accent); }
    &:focus-visible thumb { background: var(--accent); scale: 1.25; } }
.setting { flex-direction: row; align-items: center; gap: 20px; }
.setting label { width: 150sp; }
.setting radio label { width: auto; }
.setting slider { width: 260px; }
.setting radio-group.segmented { align-self: center; border-radius: 12px; padding: 4px; gap: 4px;
    & radio { width: 82sp; font-size: 20px; padding: 6px 0; border-radius: 9px; justify-content: center; & mark { display: none; } }
    & radio:checked { background: var(--accent); color: var(--on-accent); } }
.seats { flex-direction: row; gap: 14px; }
.seat { width: 214sp; height: 344sp; align-items: center; gap: 4px; padding: 14px 18px; }
.keys { align-self: stretch; margin: 5px 0 0 0; }
.key { flex-direction: row; justify-content: space-between; align-items: center; }
.seat.free { justify-content: center; }
.seat .portrait { size: 122px 110px; }
.special { gap: 8px; }
.special .wrap { width: 480sp; font-size: 22px; margin: 0 0 10px 0; }
.controls { gap: 2px; }
.control { flex-direction: row; gap: 6px; align-items: center; }
.control .what { width: 236sp; }
.control .device { width: 326sp; font-size: 20px; opacity: 0.8; }
.control .press { width: 160sp; padding: 3px 6px; font-size: 19px; justify-content: center; }
.control .press:empty { opacity: 0.6; }
.control .press:listening { background: var(--accent); color: var(--on-accent); }
.controls .note { font-size: 20px; color: var(--accent); height: 28sp; margin: 6px 0 0 0; }
.picture { gap: 2px; }
.stage { flex-direction: row; gap: 8px; align-items: center; font-size: 20px; }
.stage .what { width: 170sp; }
.stage:own .what { color: var(--accent); }
.stage .version { width: 250sp; }
.stage .quality { width: 160sp; }
.stage .quality:none { opacity: 0; }
stepper { flex-direction: row; justify-content: space-between; align-items: center; padding: 1px 10px; border-radius: 10px;
    background: var(--surface-sunken); font-size: 18px; cursor: pointer;
    &:hover { background: var(--mine); }
    &:focus-visible { background: var(--accent); color: var(--on-accent); } }
stepper .arrow { padding: 0 6px; }
.picture .note { width: 596sp; font-size: 18px; color: var(--accent); height: 50sp; margin: 4px 0 0 0; white-space: normal; }
.loading { align-items: end; justify-content: end; background: #14241a; }

/* ----------------------------------------------------------------- online */
.online { width: 500sp; }
.online .wrap { width: 440sp; }
.online text-field { width: 260sp; }
.online radio-group.segmented { align-self: start; border-radius: 12px; padding: 4px; gap: 4px;
    & radio { width: 128sp; font-size: 20px; padding: 6px 0; border-radius: 9px; justify-content: center; & mark { display: none; } }
    & radio:checked { background: var(--accent); color: var(--on-accent); } }
.countdown { font-size: 104px; color: var(--accent); text-outline-width: 4; text-outline-color: #4a1d05; }
.problem { border-color: #ff7a2e; padding: 10px 22px; margin: 10px 0 0 0; align-self: start; font-size: 21px; }
.races { gap: 8px; min-height: 190px; }
.races button { flex-direction: column; align-items: start; padding: 7px 18px; gap: 0; font-size: 22px; }
.races button:focus-visible .small { color: var(--on-accent); }
.lobby button { font-size: 20px; padding: 8px 18px; }
.small-tracks { display: grid; grid-columns: 218sp 218sp; gap: 7px; width: 443sp; }
