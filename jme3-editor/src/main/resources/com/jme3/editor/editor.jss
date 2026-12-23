/* What the scene editor adds to the default look. */
.light-marker {
    size: 26px;
    padding: 0;
    border-radius: 50%;
    background: rgba(20, 22, 28, 0.75);
    border-color: rgba(255, 214, 120, 0.7);
    color: #ffd678;
    translate-y: 13px;
    pointer-events: all;
}
.studio-note {
    position: absolute;
    left: 10px;
    bottom: 10px;
    padding: 4px 10px;
    font-size: 12px;
    color: var(--text-dim);
    background: rgba(20, 22, 28, 0.75);
    border-radius: 6px;
    pointer-events: none;
}
.empty-marker {
    size: 12px;
    min-width: 0;
    padding: 0;
    border-radius: 3px;
    background: rgba(20, 22, 28, 0.6);
    border-color: rgba(130, 200, 255, 0.9);
    translate-y: 6px;
    pointer-events: all;
}
.decal-marker {
    size: 12px;
    min-width: 0;
    padding: 0;
    border-radius: 50%;
    background: rgba(20, 22, 28, 0.6);
    border-color: rgba(120, 230, 160, 0.9);
    translate-y: 6px;
    pointer-events: all;
}
.empty-marker.named, .decal-marker.named {
    width: auto;
    height: auto;
    padding: 1px 5px;
    font-size: 11px;
    color: #dfefff;
    translate-y: 9px;
}
.chosen .light-marker, .chosen .empty-marker, .chosen .decal-marker {
    background: #ffb03a;
    border-color: #ffffff;
    color: #14161c;
}
.play-note {
    position: absolute;
    left: 50%;
    top: 10px;
    translate-x: -50%;
    padding: 6px 14px;
    font-size: 13px;
    color: #10131a;
    background: #6fd08c;
    border-radius: 6px;
    pointer-events: none;
}
terrain-brush {
    color: #ffffff;
}
