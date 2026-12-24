/* Strong contrast for the parts that only this game has. It goes on top of jaime.jss. */
.page.shaded { background: rgba(0, 0, 0, 0.8); }
.panel { background: #000000; border-color: var(--line); box-shadow: none; }
.card { background: #000000; border-color: var(--line); box-shadow: none;
    &:hover { background: var(--pointed); }
    &:focus-visible { border-color: var(--accent); box-shadow: var(--focus); }
    &:disabled { opacity: 1; color: var(--off); border-color: #6b6b6b; }
}
.card:disabled .motto { color: var(--off); }
button {
    background: #000000; border-color: var(--line); box-shadow: none;
    &.primary { background: #000000; border-color: var(--line); color: var(--text); }
    &:hover, &.primary:hover { background: var(--pointed); }
    &:focus-visible, &.primary:focus-visible { background: var(--accent); color: var(--on-accent); border-color: #000000; box-shadow: var(--focus); }
    &:focus-visible:hover, &:focus-visible:pressed, &.primary:focus-visible:hover, &.primary:focus-visible:pressed { background: var(--accent); color: var(--on-accent); }
}
stepper { border: 2px var(--line); background: #000000;
    &:hover { background: var(--pointed); }
    &:focus-visible, &:focus-visible:hover { background: var(--accent); color: var(--on-accent); border-color: #000000; }
}
slider track { background: #6b6b6b; }
slider range { background: var(--accent); }
radio-group.segmented { border-color: var(--line); }

#hud { text-outline-width: 4px; text-outline-color: #000000; }
#hud .message .small, #hud .prompt { color: #ffffff; }
#hud .talk { background: #000000; border-color: var(--line); color: #ffffff; }
#hud .talk .name { background: #000000; border-color: var(--line); color: var(--accent); }
.story .told, .story .result, .story .thanks { text-outline-width: 6px; text-outline-color: #000000; }
