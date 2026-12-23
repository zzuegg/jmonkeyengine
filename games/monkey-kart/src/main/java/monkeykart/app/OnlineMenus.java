package monkeykart.app;

import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.UdpNetwork;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.TextInput;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import monkeykart.online.OnlineGame;
import monkeykart.online.RaceGuest;
import monkeykart.online.RaceHost;
import monkeykart.race.Race;

/** The pages for races with players on other computers: host or join, and the lobby. */
final class OnlineMenus {

    private static final Logger LOG = Logger.getLogger(OnlineMenus.class.getName());
    static final int PORT = 24642;

    private final Menus menus;
    private final Records records;
    private final List<String> tracks;
    private OnlineGame game;
    /** The race that is shown or loading, or null. */
    private Race shownRace;
    /** Why the last game has ended, or null. */
    private String problem;
    /** What the lobby shows, which is only rebuilt when this changes. */
    private String shownLobby;
    private UiElement players;
    private Label choice;
    private Label notice;
    private boolean inLobby;

    OnlineMenus(Menus menus, Records records, List<String> tracks) {
        this.menus = menus;
        this.records = records;
        this.tracks = tracks;
    }

    /** @return the group that this player belongs to, or null */
    OnlineGame game() {
        return game;
    }

    // ---- finding each other

    /** The page on which to host or to join. */
    void showEntrance() {
        inLobby = false;
        TextInput name = new TextInput(records.text("name", menus.driver().label));
        name.setPlaceholder("Your name");
        name.onChange(value -> records.setText("name", value));
        TextInput address = new TextInput(records.text("address", ""));
        address.setPlaceholder("Address of the host");
        address.onChange(value -> records.setText("address", value));
        Runnable join = () -> join(address.getValue());
        address.onSubmit(value -> join.run());
        Button host = menus.button("Host a race", this::host);
        host.addClass("primary");
        Button enter = menus.button("Join", join);
        UiElement content = Menus.panel().addClass("online").add(Menus.label("Race online", "heading"));
        if (problem != null) {
            content.add(Menus.label(problem, "wrap", "problem"));
        }
        content.add(new UiElement().addClass("setting").add(Menus.label("Your name"), name), host,
                Menus.label("Or join somebody who hosts a race:", "small"), Menus.row(address, enter),
                Menus.row(menus.button("Back", this::back)).css("margin: 10px 0 0 0"));
        problem = null;
        menus.open(Menus.page("shade").add(content), this::back, host);
    }

    private void back() {
        records.save();
        menus.chooseDriver(RaceSetup.Mode.ONLINE);
    }

    private String name() {
        return records.text("name", menus.driver().label);
    }

    private void host() {
        records.save();
        RaceHost.prepareNetwork();
        TransportSettings settings = new TransportSettings();
        settings.setMaxConnections(OnlineGame.MOST_PLAYERS);
        try {
            game = new RaceHost(UdpNetwork.createServer(OnlineGame.GAME, OnlineGame.VERSION, PORT, settings),
                    menus.getApplication().getAssetManager(), name(), menus.driver(), menus.track());
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Can't host", e);
            fail("Hosting did not work. Is another race open on this computer?");
            return;
        }
        chooseLevel();
        showLobby();
    }

    private void join(String address) {
        String target = address.strip();
        if (target.isEmpty()) {
            fail("Type the address that the host sees in the lobby.");
            return;
        }
        records.save();
        int port = PORT;
        int colon = target.lastIndexOf(':');
        if (colon > 0 && target.indexOf(':') == colon) {
            try {
                port = Integer.parseInt(target.substring(colon + 1));
            } catch (NumberFormatException e) {
                fail("The number after the colon is wrong.");
                return;
            }
            target = target.substring(0, colon);
        }
        RaceGuest.prepareNetwork();
        try {
            game = new RaceGuest(UdpNetwork.connectToServer(OnlineGame.GAME, OnlineGame.VERSION, target, port,
                    new TransportSettings()), menus.getApplication().getAssetManager(), name(), menus.driver());
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.INFO, "Can't connect", e);
            fail("There is no computer with this address.");
            return;
        }
        Button cancel = menus.button("Cancel", this::leave);
        menus.open(Menus.page("shade").add(Menus.panel().add(Menus.label("Connecting...", "heading"),
                Menus.row(cancel))), this::leave, cancel);
    }

    private void fail(String reason) {
        problem = reason;
        showEntrance();
    }

    // ---- the lobby

    void showLobby() {
        inLobby = true;
        shownLobby = null;
        players = new UiElement().addClass("narrow");
        choice = Menus.label("", "ability");
        notice = Menus.label("", "wrap");
        UiElement facts = Menus.panel().addClass("narrow", "lobby").add(choice);
        Button first;
        Button leave = menus.button("Leave", this::leave);
        if (game instanceof RaceHost) {
            RaceHost host = (RaceHost) game;
            UiElement list = new UiElement().addClass("tracks", "small-tracks");
            List<Button> buttons = new ArrayList<>();
            for (String each : tracks) {
                buttons.add(menus.button(menus.load(each).definition().name, () -> {
                    menus.setTrack(each);
                    host.choose(each, host.difficulty());
                    mark(buttons, tracks.indexOf(each));
                }));
            }
            buttons.forEach(list::add);
            mark(buttons, tracks.indexOf(host.track()));
            first = menus.button("Start", () -> host.startRace(System.nanoTime()));
            first.addClass("primary");
            facts.add(list, menus.levels(this::chooseLevel));
        } else {
            first = leave;
        }
        facts.add(notice, first == leave ? Menus.row(leave) : Menus.row(leave, first));
        UiElement content = Menus.page("choice").add(Menus.label("Lobby", "heading"),
                Menus.row(Menus.panel().add(players), facts).css(
                        "gap: 22px; align-items: start; margin: 14px 0 0 0"));
        menus.showDriver();
        menus.open(content, null, first);
        fillLobby();
    }

    private static void mark(List<Button> buttons, int chosen) {
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).setState("checked", i == chosen);
        }
    }

    private void chooseLevel() {
        ((RaceHost) game).choose(game.track(), menus.skill());
    }

    private void fillLobby() {
        StringBuilder state = new StringBuilder();
        for (OnlineGame.Player player : game.players()) {
            state.append(player.name()).append('/').append(player.driver()).append('\n');
        }
        state.append(game.track()).append(game.difficulty()).append(game.isRaceOfOthers()).append(game.self());
        if (state.toString().equals(shownLobby)) {
            return;
        }
        shownLobby = state.toString();
        players.detachAllChildren();
        List<? extends OnlineGame.Player> all = game.players();
        for (int i = 0; i < OnlineGame.MOST_PLAYERS; i++) {
            boolean taken = i < all.size();
            UiElement line = new UiElement().addClass("line").add(Menus.label(i + 1 + ".", "rank"),
                    Menus.label(taken ? all.get(i).name() : "free, or the computer", "name", taken ? "taken" : "small"),
                    Menus.label(taken ? all.get(i).driver().label.split(" ")[0] : "", "small"));
            if (i == game.self()) {
                line.addClass("player");
            }
            players.add(line);
        }
        boolean isHost = game instanceof RaceHost;
        choice.setText(isHost ? "What to race" : menus.load(game.track()).definition().name + ", "
                + Menus.levelName(game.difficulty()));
        notice.setText(isHost ? "Others join with this address: " + addresses()
                : game.isRaceOfOthers() ? "The others are racing. You are part of the next race."
                : "The host starts the race.");
    }

    /** @return where other computers in the same network find this one */
    private static String addresses() {
        List<String> found = new ArrayList<>();
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (network.isUp() && !network.isLoopback() && !network.isVirtual()) {
                    for (InetAddress address : Collections.list(network.getInetAddresses())) {
                        if (address instanceof Inet4Address) {
                            found.add(address.getHostAddress());
                        }
                    }
                }
            }
        } catch (IOException e) {
            LOG.log(Level.INFO, "Can't list the addresses", e);
        }
        return found.isEmpty() ? "localhost" : String.join(" or ", found);
    }

    // ---- what happens meanwhile

    /** Lets the others leave as well if this player hosts. */
    void leave() {
        boolean wasRacing = shownRace != null;
        close();
        if (wasRacing) {
            menus.backToMenu(this::showEntrance);
        } else {
            showEntrance();
        }
    }

    void close() {
        inLobby = false;
        shownRace = null;
        if (game != null) {
            game.close();
            game = null;
        }
    }

    /** @param isShown whether the race is on the screen, which then moves the game on itself */
    void update(float tpf, boolean isShown) {
        if (game == null) {
            return;
        }
        if (!isShown) {
            game.update(tpf);
        }
        if (game.failure() != null) {
            problem = game.failure();
            leave();
        } else if (game.race() != shownRace) {
            shownRace = game.race();
            inLobby = false;
            if (shownRace != null) {
                menus.start(() -> new RaceState(game, records));
            } else {
                menus.backToMenu(this::showLobby);
            }
        } else if (inLobby) {
            fillLobby();
        } else if (shownRace == null && !isShown && players == null && game.self() >= 0) {
            showLobby();
        }
    }
}
