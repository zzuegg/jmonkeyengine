package monkeykart.app;

import com.jme3.math.FastMath;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import java.util.List;
import monkeykart.online.OnlineGame;
import monkeykart.online.QuickRace;

/** The page of a quick match while the player waits: who is there, and how many seconds are left. */
final class QuickPage {

    private final Menus menus;
    private final UiElement content;
    private final Label seconds = Menus.label("", "countdown");
    private final Label title = Menus.label("", "ability");
    private final Label words = Menus.label("", "wrap");
    private final UiElement players = new UiElement().addClass("narrow");
    private final Button alone;
    private String shown;

    /**
     * @param race lets the player race the computer without waiting any longer
     * @param leave goes back to the title
     */
    QuickPage(Menus menus, Runnable race, Runnable leave) {
        this.menus = menus;
        alone = menus.button("Race the computer now", race);
        Button back = menus.button("Leave", leave);
        UiElement wait = Menus.panel().addClass("narrow", "lobby").add(title, seconds.css("align-self: center"), words,
                Menus.row(back, alone));
        content = Menus.page("choice").add(Menus.label("Play online", "heading"),
                Menus.row(Menus.panel().add(players), wait).css(
                        "gap: 22px; align-items: start; margin: 14px 0 0 0"));
        menus.showDriver(menus.driver());
        // Nothing has the focus, so that one press too many does not end the search.
        menus.open(content, leave, null);
    }

    boolean isOpen() {
        return content.getParent() != null;
    }

    /**
     * @param game the group so far, or null
     * @param name the player's name, for as long as there is no group
     * @param waited for how many seconds the player has been waiting for somebody else
     * @param track the name of the track, as players see it
     */
    void update(OnlineGame game, String name, float waited, String track) {
        boolean isKnown = game != null && game.self() >= 0 && game.self() < game.players().size();
        List<? extends OnlineGame.Player> all = isKnown ? game.players() : List.of();
        boolean hasOthers = all.size() > 1;
        boolean isLate = hasOthers && game.isRaceOfOthers();
        int left = (int) FastMath.ceil(Math.max(0f, hasOthers ? game.untilStart() : QuickRace.PATIENCE - waited));
        StringBuilder state = new StringBuilder().append(left).append(isLate).append(track);
        for (OnlineGame.Player player : all) {
            state.append(player.name()).append('/').append(player.driver()).append('\n');
        }
        if (state.toString().equals(shown)) {
            return;
        }
        shown = state.toString();
        seconds.setText(isLate ? "" : Integer.toString(left));
        title.setText(!hasOthers ? "Looking for players" : isLate ? "They are racing" : "Next: " + track);
        words.setText(!hasOthers ? "If nobody comes in time, you race the computer."
                : isLate ? "You are part of the next race, which starts when this one is over."
                : "The race starts by itself. Others can still join.");
        boolean isUseful = !hasOthers || isLate;
        alone.setCullHint(isUseful ? CullHint.Inherit : CullHint.Always);
        // Otherwise it could still be pressed, if it has the focus.
        alone.setEnabled(isUseful);
        players.detachAllChildren();
        if (isKnown) {
            // Somebody else may have taken the chosen one before.
            menus.showDriver(all.get(game.self()).driver());
        }
        for (int i = 0; i < OnlineGame.MOST_PLAYERS; i++) {
            boolean isOwn = isKnown ? i == game.self() : i == 0;
            boolean isTaken = isOwn || i < all.size();
            String who = i < all.size() ? all.get(i).name() : isOwn ? name : "free, or the computer";
            String driver = i < all.size() ? all.get(i).driver().label : isOwn ? menus.driver().label : "";
            players.add(OnlineMenus.playerLine(i, who, driver, isTaken, isOwn));
        }
    }
}
