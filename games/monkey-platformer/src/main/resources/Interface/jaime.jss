/* The look of the menus and of everything over the picture. It goes on top of the default style sheet of jme3-ui. */
root {
    --surface: rgba(58, 30, 12, 0.88);
    --surface-raised: #7a4219;
    --surface-sunken: #2c1607;
    --line: #a9652a;
    --text: #fff5dc;
    --text-dim: #e2c08e;
    --accent: #ffb52e;
    --accent-hover: #ffc95e;
    --accent-pressed: #e09412;
    --on-accent: #3a1c05;
    --radius: 18px;
    font: "Interface/Fonts/Fredoka/Fredoka-Medium.ttf";
    font-size: 21px;
}

/* ------------------------------------------------------- over the picture */

#hud { position: absolute; z-index: -1; inset: 0; pointer-events: none; text-outline-width: 2.4px; text-outline-color: rgba(38, 17, 5, 0.85); }
#hud .face { position: absolute; left: 28px; top: 26px; size: 94px; }
#hud .health { position: absolute; inset: 0; image-fit: contain; }
#hud .firefly { position: absolute; left: 22px; top: 22px; size: 50px; background-image: "Effects/spark.png"; }
#hud .worn { position: absolute; left: 62px; top: 62px; size: 50px; image-fit: contain; }
#hud .belt { flex-direction: row; align-items: center; gap: 8px; height: 72px; }
#hud .choice { size: 46px; image-fit: contain; opacity: 0.75; }
#hud .chosen { size: 70px; opacity: 1; }
#hud .mask { position: absolute; left: 150px; top: 30px; gap: 2px; font: "Interface/Fonts/Fredoka/Fredoka-SemiBold.ttf"; font-size: 28px; }
#hud .counters { position: absolute; right: 28px; top: 24px; width: 150sp; gap: 8px; }
#hud .counter { white-space: nowrap; flex-direction: row; align-items: center; gap: 12px; font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; font-size: 38px; }
#hud .icon { size: 50px; image-fit: contain; }
.mango { background-image: "Interface/mango.png"; }
.lantern { background-image: "Interface/lantern.png"; }
#hud .message { position: absolute; left: 0; right: 0; bottom: 92px; align-items: center; gap: 6px; text-align: center; }
#hud .big { white-space: nowrap; font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; font-size: 60px; color: var(--accent); text-outline-width: 4px;
    text-shadow: 0 4px 6px rgba(0, 0, 0, 0.45); }
#hud .small { font: "Interface/Fonts/Fredoka/Fredoka-SemiBold.ttf"; font-size: 30px; align-self: stretch; padding: 0 200px; }

#hud .key { min-width: 38sp; height: 38sp; padding: 3px 9px 0 9px; border-radius: 12px; border: 2px #5a2c0e; background: #fff5dc; color: #3a1c05;
    text-align: center; text-outline-width: 0; font: "Interface/Fonts/Fredoka/Fredoka-SemiBold.ttf"; font-size: 24px;
    box-shadow: 0 4px 0 rgba(45, 20, 5, 0.9); }
#hud .prompt { position: absolute; left: 0; right: 0; bottom: 40px; flex-direction: row; align-items: center; justify-content: center; gap: 12px; white-space: nowrap;
    font: "Interface/Fonts/Fredoka/Fredoka-SemiBold.ttf"; font-size: 27px; }
#hud .talk { position: absolute; left: 50%; bottom: 34px; width: 760px; translate-x: -380; flex-direction: row; gap: 14px; padding: 30px 34px 24px 34px; min-height: 130sp;
    border-radius: 30px; border: 4px var(--line); background: linear-gradient(180deg, rgba(255, 246, 224, 0.97), rgba(250, 226, 178, 0.97));
    box-shadow: 0 14px 40px rgba(0, 0, 0, 0.45); color: #3a1c05; text-outline-width: 0; }
#hud .talk .name { position: absolute; left: 30px; top: -26px; padding: 5px 20px 7px 20px; border-radius: 18px; background: #8a4818; border: 3px var(--line);
    color: #fff5dc; font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; font-size: 26px; }
#hud .talk .words { font-size: 28px; line-height: 1.15; flex: 1; }
#hud .talk .key { align-self: end; margin: 0 -12px -2px 0; white-space: nowrap; }

/* ----------------------------------------------------------- between worlds */

#cover { position: absolute; inset: 0; z-index: 2000; align-items: center; justify-content: center; gap: 8px; background: #140a05; }
#cover .big, #cover .small { white-space: nowrap; }
#cover .big { font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; font-size: 76px; color: var(--accent); }
#cover .small { font-size: 28px; color: var(--text-dim); }

/* -------------------------------------------------------------------- menus */

.page { position: absolute; inset: 0; }
.page.shaded { background: rgba(20, 9, 3, 0.55); align-items: center; justify-content: center; }
.page.side { padding: 44px 0 40px 76px; align-items: start; }

.logo { align-items: start; margin: 0 0 30px 0; rotate: -3deg; font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; }
.logo .jaime { font-size: 148px; line-height: 0.86; color: #ffb52e; text-outline-width: 9px; text-outline-color: #4a2008;
    text-shadow: 0 9px 0 rgba(58, 24, 6, 0.85); }
.logo .rest { font-size: 47px; color: #fff5dc; margin: 6px 0 0 8px; text-outline-width: 6px; text-outline-color: #4a2008;
    text-shadow: 0 5px 0 rgba(58, 24, 6, 0.85); }

/* the end of the game */
.page.story { align-items: center; justify-content: end; padding: 0 0 84px 0; }
.story .told { font-size: 34px; color: #fff5dc; width: 1080px; text-align: center; text-outline-width: 4px; text-outline-color: rgba(38, 17, 5, 0.9); }
.story .finale { position: absolute; inset: 0; align-items: center; justify-content: center; gap: 12px; padding: 0 0 90px 0; }
.story .end { font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; font-size: 150px; color: #ffb52e; text-outline-width: 9px;
    text-outline-color: #4a2008; text-shadow: 0 9px 0 rgba(58, 24, 6, 0.85); }
.story .result, .story .thanks { font-size: 36px; color: #fff5dc; text-outline-width: 4px; text-outline-color: rgba(38, 17, 5, 0.9); }
.story .engine { font-size: 24px; color: #ffd98f; text-outline-width: 3px; text-outline-color: rgba(38, 17, 5, 0.9); }
.story .on { position: absolute; right: 34px; bottom: 26px; }

.panel {
    padding: 28px 34px 30px 34px;
    gap: 14px;
    border-radius: 30px;
    border: 4px var(--line);
    background: linear-gradient(180deg, rgba(104, 56, 22, 0.96), rgba(62, 31, 12, 0.96));
    box-shadow: 0 18px 50px rgba(0, 0, 0, 0.55), inset 0 2px 0 rgba(255, 220, 160, 0.25);
}
.panel .heading { font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; font-size: 44px; color: var(--accent); align-self: center;
    text-outline-width: 3px; text-outline-color: #3a1805; }
.buttons { gap: 12px; align-items: stretch; width: 330sp; }

button {
    padding: 11px 26px 12px 26px;
    min-height: 54sp;
    border: 3px #5a2c0e;
    border-radius: 27px;
    background: linear-gradient(180deg, #9a5522, #713913);
    box-shadow: 0 5px 0 rgba(45, 20, 5, 0.9), inset 0 2px 0 rgba(255, 220, 160, 0.28);
    font: "Interface/Fonts/Fredoka/Fredoka-SemiBold.ttf";
    font-size: 25px;
    &:hover { background: linear-gradient(180deg, #b0662c, #85461a); border-color: #5a2c0e; }
    &:focus-visible, &.primary:focus-visible {
        background: linear-gradient(180deg, #ffd064, #f7a01d);
        color: var(--on-accent);
        scale: 1.05;
        border-color: #fff0c4;
        box-shadow: 0 6px 0 rgba(45, 20, 5, 0.9), 0 0 26px rgba(255, 190, 70, 0.6);
    }
    &:pressed { scale: 0.97; background: #713913; }
    /* yellow is only for the one that Enter or A chooses */
    &.primary { background: linear-gradient(180deg, #9a5522, #713913); border-color: #e0a044; color: var(--text); }
    &.primary:hover { background: linear-gradient(180deg, #b0662c, #85461a); border-color: #e0a044; }
    &.small { min-height: 40sp; padding: 5px 16px 6px 16px; font-size: 19px; border-radius: 20px; }
}

.keys { position: absolute; right: 34px; bottom: 26px; flex-direction: row; gap: 22px; font-size: 20px;
    text-outline-width: 2px; text-outline-color: rgba(38, 17, 5, 0.85); }

/* saved games and worlds */
.cards { flex-direction: row; gap: 18px; }
.card {
    width: 246sp;
    padding: 18px;
    gap: 8px;
    align-items: center;
    border: 3px #5a2c0e;
    border-radius: 24px;
    background: linear-gradient(180deg, #9a5522, #713913);
    cursor: pointer;
    box-shadow: 0 5px 0 rgba(45, 20, 5, 0.9);
    transition: scale 0.12s ease-out;
    &:hover { background: linear-gradient(180deg, #b0662c, #85461a); }
    &:focus-visible { border-color: #fff0c4; scale: 1.04; box-shadow: 0 6px 0 rgba(45, 20, 5, 0.9), 0 0 26px rgba(255, 190, 70, 0.6); }
    &:disabled { opacity: 0.55; cursor: default; }
}
.card .name { font: "Interface/Fonts/Fredoka/Fredoka-SemiBold.ttf"; font-size: 25px; }
.card .row { font: "Interface/Fonts/JaimeTitle/JaimeTitle-Regular.ttf"; font-size: 32px; }
.card .row .lantern { size: 42px; image-fit: contain; }
.card .motto { font-size: 18px; color: var(--text-dim); text-align: center; }
/* leaves room for the names of buttons in the corner */
.panel .short { align-self: start; width: 300sp; }
.map { gap: 12px; }
.map .cards { gap: 14px; }
.map .card { width: 270px; height: 122sp; padding: 9px 8px; gap: 2px; border-radius: 20px; }
.map .card .name { font-size: 21px; text-align: center; }
.map .card .row { font-size: 27px; }
.map .card .row .lantern { size: 34px; }
.map .card .motto { font-size: 16px; }

/* options */
.options { width: 640sp; gap: 11px; }
.option { flex-direction: row; align-items: center; justify-content: space-between; min-height: 40sp; }
.option slider { width: 280px; }
.option .both { flex-direction: row; align-items: center; gap: 12px; }
slider track { size: 10px; border-radius: 5px; background: var(--surface-sunken); }
slider range { border-radius: 5px; background: linear-gradient(90deg, #ee9417, #ffc95e); }
slider thumb { size: 28px; border: 3px #5a2c0e; background: #fff5dc; }
slider:focus-visible thumb { background: var(--accent); box-shadow: 0 0 0 4px rgba(255, 240, 196, 0.9); }
switch { align-self: center; }
switch track { size: 62px 34px; padding: 4px; border-radius: 17px; background: var(--surface-sunken); }
switch knob { size: 26px; background: #fff5dc; }
switch:hover track { background: #45240d; }
switch:checked track { background: var(--accent); }
switch:checked knob { translate-x: 28px; }
switch:focus-visible track { box-shadow: 0 0 0 4px rgba(255, 240, 196, 0.9); }
radio-group.segmented { background: var(--surface-sunken); border-color: #5a2c0e; border-radius: 20px; padding: 4px;
    & radio { padding: 5px 20px; border-radius: 16px; }
    & radio:checked { background: var(--accent); color: var(--on-accent); }
    & radio:focus-visible { box-shadow: 0 0 0 4px rgba(255, 240, 196, 0.9); }
}

.pair { flex-direction: row; gap: 16px; }
.pair button { flex: 1; }

/* every stage of the picture */
.picture { gap: 2px; }
.stage { flex-direction: row; gap: 8px; align-items: center; font-size: 18px; }
.stage .what { width: 170sp; }
.stage:own .what { color: var(--accent); }
.stage .version { width: 240sp; }
.stage .quality { width: 150sp; }
.stage .quality:none { opacity: 0; }
stepper { flex-direction: row; justify-content: space-between; align-items: center; min-height: 27sp; padding: 0 10px 1px 10px;
    border-radius: 14px; background: var(--surface-sunken); font-size: 17px; cursor: pointer;
    &:hover { background: #45240d; }
    &:focus-visible { background: var(--accent); color: var(--on-accent); }
}
stepper .arrow { padding: 0 6px; }
.picture .note { width: 576sp; font-size: 17px; color: var(--accent); height: 46sp; margin: 3px 0 0 0; white-space: normal; }

/* the controls */
.controls { gap: 2px; }
.control { flex-direction: row; gap: 6px; align-items: center; font-size: 19px; }
.control .what { width: 236sp; }
.control .device { width: 326sp; font-size: 18px; color: var(--text-dim); }
.control .press { width: 160sp; min-height: 26sp; padding: 1px 6px 2px 6px; border-width: 2px; border-radius: 14px; font-size: 17px; justify-content: center; box-shadow: none; }
.control .press:empty { opacity: 0.6; }
.control .press:listening { background: var(--accent); color: var(--on-accent); }
.controls .note { font-size: 18px; color: var(--accent); height: 24sp; margin: 3px 0 0 0; }
/* the page is as high as the screen, and its buttons leave room for the names of keys in the corner */
.panel.tall { padding: 10px 34px 14px 34px; gap: 5px; }
.tall .heading { font-size: 34px; }
.tall .pair button { flex: 0 0 auto; width: 250sp; min-height: 42sp; padding: 5px 16px 6px 16px; font-size: 22px; }
.tip { font-size: 17px; color: var(--text-dim); }
