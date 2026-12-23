package monkeykart.app;

import com.jme3.network.Server;
import com.jme3.network.discovery.DirectorySettings;
import com.jme3.network.discovery.GameDirectory;
import com.jme3.network.discovery.GameInfo;
import com.jme3.network.discovery.GameListing;
import com.jme3.network.discovery.HostedGame;
import com.jme3.network.discovery.JoinAttempt;
import com.jme3.network.discovery.JoinException;
import com.jme3.network.discovery.Visibility;
import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.UdpNetwork;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.TextField;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import monkeykart.online.OnlineGame;
import monkeykart.online.RaceGuest;
import monkeykart.online.RaceHost;
import monkeykart.race.Race;

/** The pages for races with players on other computers: host or join, and the lobby. */
final class OnlineMenus {

    private static final Logger LOG = Logger.getLogger(OnlineMenus.class.getName());
    private static final int MOST_LISTED = 5;
    /** How often the list of races is looked at, in seconds. */
    private static final float LOOK = 0.5f;
    /** Free public servers that pass on the list of races and the requests to join. The options can name others. */
    private static final String RELAYS = "wss://relay.damus.io,wss://nos.lol,wss://relay.primal.net";
    /** Tells a computer its own address on the internet. */
    private static final String STUN = "stun.cloudflare.com:3478";
    private static final String TRACK = "track";
    private static final String RACING = "racing";

    private final Menus menus;
    private final Records records;
    private final List<String> tracks;
    /** Finds races. Null until the first visit, because it talks to the network. */
    private GameDirectory directory;
    /** Whether relays are known, so that players can meet on the internet. */
    private boolean hasRelays;
    private OnlineGame game;
    /** Null for a guest. */
    private Server server;
    private HostedGame hosted;
    private JoinAttempt attempt;
    /** The race that is shown or loading, or null. */
    private Race shownRace;
    /** Why the last game has ended, or null. */
    private String problem;
    /** What the lobby or the list shows, which is only rebuilt when this changes. */
    private String shownState;
    private UiElement list;
    private UiElement players;
    private Label choice;
    private Label notice;
    /** What the player has typed, to correct it if it was wrong. */
    private String typedCode = "";
    /** Which race each button of the list joins. */
    private final List<String> listed = new ArrayList<>();
    private boolean isConnecting;
    private boolean inLobby;
    private float untilLook;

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

    private void openDirectory() {
        if (directory != null) {
            return;
        }
        DirectorySettings settings = new DirectorySettings(OnlineGame.GAME, OnlineGame.VERSION);
        hasRelays = addServers("relays", RELAYS, settings::addRelay);
        addServers("stun", STUN, settings::addStunServer);
        directory = new GameDirectory(settings);
    }

    /** @return whether there is at least one server that can be used */
    private boolean addServers(String option, String otherwise, Consumer<String> use) {
        boolean isAny = false;
        for (String address : records.text(option, otherwise).split(",")) {
            if (!address.isBlank()) {
                try {
                    use.accept(address.strip());
                    isAny = true;
                } catch (IllegalArgumentException e) {
                    LOG.log(Level.WARNING, "Not a usable address in the options: " + address, e);
                }
            }
        }
        return isAny;
    }

    /** The page on which to host or to join. */
    void showEntrance() {
        openDirectory();
        directory.startSearch();
        inLobby = false;
        shownState = null;
        untilLook = 0f;
        TextField name = new TextField(records.text("name", menus.driver().label));
        name.onChange(value -> records.setText("name", value));
        RadioGroup<Visibility> visibility = new RadioGroup<>(visibility());
        visibility.option(Visibility.LOCAL, "Nearby").option(Visibility.PRIVATE, "With a code");
        if (hasRelays) {
            visibility.option(Visibility.PUBLIC, "Everybody");
        }
        visibility.onChange(value -> records.setText("visibility", value.name()));
        visibility.addClass("segmented");
        Button host = menus.button("Host a race", this::host);
        host.addClass("primary");
        TextField code = new TextField(typedCode);
        code.onChange(value -> typedCode = value);
        code.setPlaceholder("Code");
        code.onSubmit(this::join);
        list = new UiElement().addClass("races");
        UiElement open = Menus.panel().addClass("online").add(Menus.label("Open races", "ability"), list,
                Menus.row(code, menus.button("Join", () -> join(code.getValue()))));
        if (hasRelays) {
            open.add(Menus.label("Searching contacts public servers, which see your internet address.", "small", "wrap"));
        }
        UiElement own = Menus.panel().addClass("online").add(
                new UiElement().addClass("setting").add(Menus.label("Your name"), name),
                Menus.label("Who can join your race?", "small"), visibility, host);
        if (hasRelays) {
            own.add(Menus.label("Players from the internet who join learn your internet address.", "small", "wrap"));
        }
        own.add(Menus.row(menus.button("Back", this::back)).css("margin: 10px 0 0 0"));
        UiElement content = Menus.page("choice").add(Menus.label("Race online", "heading"));
        if (problem != null) {
            content.add(Menus.panel().addClass("problem", "online").add(Menus.label(problem, "wrap")));
        }
        content.add(Menus.row(own, open).css("gap: 22px; align-items: start; margin: 14px 0 0 0"));
        problem = null;
        menus.showDriver(menus.driver());
        menus.open(content, this::back, host);
        fillList();
    }

    private Visibility visibility() {
        try {
            Visibility wanted = Visibility.valueOf(records.text("visibility", Visibility.LOCAL.name()));
            return wanted == Visibility.PUBLIC && !hasRelays ? Visibility.LOCAL : wanted;
        } catch (IllegalArgumentException e) {
            return Visibility.LOCAL;
        }
    }

    private void fillList() {
        List<GameListing> games = new ArrayList<>(directory.getGames());
        // Those that can be joined at once come first, because not all fit.
        games.sort(Comparator.comparingInt(each -> each.getInfo().isFull() ? 2
                : each.getInfo().get(RACING) != null ? 1 : 0));
        boolean isOffline = hasRelays && !directory.isOnline();
        StringBuilder state = new StringBuilder("races").append(isOffline);
        for (GameListing each : games) {
            state.append(each.getId()).append(each.getInfo());
        }
        if (state.toString().equals(shownState)) {
            return;
        }
        shownState = state.toString();
        int focused = -1;
        for (int i = 0; i < list.getQuantity(); i++) {
            focused = ((UiElement) list.getChild(i)).hasState("focus") ? i : focused;
        }
        String wanted = focused >= 0 && focused < listed.size() ? listed.get(focused) : null;
        list.detachAllChildren();
        listed.clear();
        for (GameListing each : games.subList(0, Math.min(MOST_LISTED, games.size()))) {
            GameInfo info = each.getInfo();
            Button button = menus.button("", () -> join(() -> directory.join(each)));
            String track = info.get(TRACK);
            button.add(Menus.label(OnlineGame.cleanText(info.getTitle(), 28), "name"), Menus.label(
                    trackName(track) + "  "
                    + (info.isFull() ? "full" : info.getPlayers() + " of " + info.getMaxPlayers())
                    + (info.get(RACING) != null ? ", racing" : "") + (each.isLocal() ? ", nearby" : ""), "small"));
            button.setEnabled(!info.isFull());
            list.add(button);
            listed.add(each.getId());
        }
        if (games.isEmpty()) {
            list.add(Menus.label(isOffline
                    ? "Looking for races. The internet can't be reached so far."
                    : "Looking for races. Host one, or type the code of a friend.", "small", "wrap"));
        } else if (focused >= 0) {
            // The same race, wherever it is now.
            int now = listed.indexOf(wanted);
            menus.focus((UiElement) list.getChild(now >= 0 ? now : Math.min(focused, listed.size() - 1)));
        }
    }

    /** @return the name to show, or nothing for a track that this game does not have */
    private String trackName(String track) {
        return track != null && tracks.contains(track) ? menus.load(track).definition().name : "";
    }

    private void back() {
        records.save();
        directory.stopSearch();
        menus.chooseDriver(RaceSetup.Mode.ONLINE);
    }

    private String name() {
        return OnlineGame.cleanName(records.text("name", menus.driver().label));
    }

    private void host() {
        records.save();
        directory.stopSearch();
        RaceHost.prepareNetwork();
        TransportSettings settings = new TransportSettings();
        // Somebody more, to tell that the race is full.
        settings.setMaxConnections(OnlineGame.MOST_PLAYERS + 4);
        try {
            server = UdpNetwork.createServer(OnlineGame.GAME, OnlineGame.VERSION, 0, settings);
            game = new RaceHost(server, menus.getApplication().getAssetManager(), name(), menus.driver(),
                    menus.track());
            hosted = directory.host(server, info(), visibility());
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Can't host", e);
            close();
            fail("Hosting does not work on this computer.");
            return;
        }
        chooseLevel();
        showLobby();
    }

    /** @return what others see of this race in the list */
    private GameInfo info() {
        GameInfo info = new GameInfo(name() + "'s race", game.players().size(), OnlineGame.MOST_PLAYERS)
                .with(TRACK, game.track());
        return game.race() == null ? info : info.with(RACING, "yes");
    }

    private void join(String code) {
        if (code.isBlank()) {
            fail("Type the code that the host sees in the lobby.");
            return;
        }
        join(() -> directory.join(code.strip()));
    }

    private void join(Supplier<JoinAttempt> next) {
        records.save();
        // Before the attempt, which makes the client.
        RaceGuest.prepareNetwork();
        attempt = next.get();
        isConnecting = true;
        Button cancel = menus.button("Cancel", this::leave);
        menus.open(Menus.page("shade").add(Menus.panel().add(Menus.label("Connecting...", "heading"),
                Menus.row(cancel))), this::leave, cancel);
    }

    /** Goes on when the other computer has answered. */
    private void finishAttempt() {
        JoinAttempt done = attempt;
        attempt = null;
        try {
            game = new RaceGuest(done.getClient(), menus.getApplication().getAssetManager(), name(),
                    menus.driver());
            directory.stopSearch();
        } catch (JoinException e) {
            LOG.log(Level.INFO, "Can't join", e);
            fail(explain(e.getReason()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail(explain(JoinException.Reason.CANCELED));
        }
    }

    private static String explain(JoinException.Reason reason) {
        switch (reason) {
            case NOT_FOUND:
                return "There is no open race with this code.";
            case OFFLINE:
                return "The internet can't be reached.";
            case NO_ANSWER:
                return "The host does not answer.";
            case FULL:
                return "This race is full.";
            case UNREACHABLE:
                return "The routers let no direct connection through. Try it the other way round: you host.";
            case REFUSED:
                return "The host did not let you in. You both need the same version of the game.";
            default:
                return "Joining was canceled.";
        }
    }

    private void fail(String reason) {
        isConnecting = false;
        problem = reason;
        showEntrance();
    }

    // ---- the lobby

    void showLobby() {
        inLobby = true;
        isConnecting = false;
        shownState = null;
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
            first = menus.button("Start", () -> {
                if (host.race() == null) {
                    host.startRace(System.nanoTime());
                }
            });
            first.addClass("primary");
            facts.add(list, menus.levels(this::chooseLevel));
        } else {
            first = leave;
        }
        facts.add(notice, first == leave ? Menus.row(leave) : Menus.row(leave, first));
        UiElement content = Menus.page("choice").add(Menus.label("Lobby", "heading"),
                Menus.row(Menus.panel().add(players), facts).css(
                        "gap: 22px; align-items: start; margin: 14px 0 0 0"));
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
        if (hosted != null) {
            state.append(hosted.getCode()).append(hosted.getProblem());
        }
        if (state.toString().equals(shownState)) {
            return;
        }
        shownState = state.toString();
        players.detachAllChildren();
        List<? extends OnlineGame.Player> all = game.players();
        if (game.self() >= 0 && game.self() < all.size()) {
            // Somebody else may have taken the chosen one before.
            menus.showDriver(all.get(game.self()).driver());
        }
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
        choice.setText(isHost ? "What to race" : trackName(game.track()) + ", "
                + Menus.levelName(game.difficulty()));
        notice.setText(isHost ? invitation()
                : game.isRaceOfOthers() ? "The others are racing. You are part of the next race."
                : "The host starts the race.");
    }

    private String invitation() {
        String trouble = hosted.getProblem();
        String code = hosted.getCode();
        String text;
        switch (hosted.getVisibility()) {
            case LOCAL:
                text = "Players in your network find this race in their list.";
                break;
            case PRIVATE:
                text = code == null ? "The code comes in a moment." : "Others join with the code " + code + ".";
                break;
            default:
                text = "Everybody finds this race in the list.";
                break;
        }
        if (trouble != null) {
            LOG.log(Level.FINE, "Trouble with hosting: {0}", trouble);
            text += hosted.getVisibility() == Visibility.LOCAL ? "" : " Players from the internet may not get in.";
        }
        return text;
    }

    // ---- what happens meanwhile

    /** Goes back to the page on which to host or to join. The others have to leave as well if this player hosts. */
    void leave() {
        boolean wasRacing = shownRace != null;
        close();
        if (wasRacing) {
            menus.backToMenu(this::showEntrance);
        } else {
            showEntrance();
        }
    }

    /** Ends everything that has to do with others. */
    void close() {
        inLobby = false;
        isConnecting = false;
        shownRace = null;
        if (attempt != null) {
            attempt.cancel();
            attempt = null;
        }
        if (hosted != null) {
            hosted.close();
            hosted = null;
        }
        if (game != null) {
            game.close();
            game = null;
        }
        server = null;
    }

    /** Closes also what looks for races, when the program ends. */
    void dispose() {
        close();
        RaceHost.awaitClosed();
        if (directory != null) {
            directory.close();
            directory = null;
        }
    }

    /** @param isShown whether the race is on the screen, which then moves the game on itself */
    void update(float tpf, boolean isShown) {
        untilLook -= tpf;
        boolean looks = untilLook <= 0f;
        if (looks) {
            untilLook = LOOK;
        }
        if (attempt != null && attempt.isDone()) {
            finishAttempt();
        }
        if (game == null) {
            if (looks && list != null && list.getParent() != null && !isConnecting) {
                fillList();
            }
            return;
        }
        if (!isShown) {
            game.update(tpf);
        }
        if (game.failure() != null) {
            problem = game.failure();
            leave();
            return;
        }
        if (looks && hosted != null && !info().toString().equals(hosted.getInfo().toString())) {
            hosted.setInfo(info());
        }
        if (game.race() != shownRace) {
            shownRace = game.race();
            inLobby = false;
            if (shownRace != null) {
                menus.start(() -> game.race() == null ? null : new RaceState(game, records, menus.held()));
            } else {
                menus.backToMenu(this::showLobby);
            }
        } else if (inLobby) {
            fillLobby();
        } else if (isConnecting && game.self() >= 0) {
            showLobby();
        }
    }

    // ---- while racing

    /** The page on top of a race, which goes on meanwhile. */
    void showPause(Runnable resume) {
        Button go = menus.button("Continue", resume);
        go.addClass("primary");
        UiElement content = Menus.panel().add(Menus.label("The race goes on", "heading"), go);
        if (game instanceof RaceHost) {
            content.add(menus.button("Back to the lobby", ((RaceHost) game)::endRace));
        }
        content.add(menus.button("Controls", () -> menus.showControls(() -> showPause(resume))),
                menus.button("Options", () -> menus.showOptions(() -> showPause(resume))),
                menus.button(game instanceof RaceHost ? "Close the race for all" : "Leave", this::leave));
        menus.open(Menus.page("shade").add(content), resume, go);
    }

    /** @return what comes after the results, the first button being the one that most players want */
    List<UiElement> afterRace() {
        List<UiElement> next = new ArrayList<>();
        if (game instanceof RaceHost) {
            next.add(menus.button("Back to the lobby", ((RaceHost) game)::endRace).addClass("primary"));
            return next;
        }
        next.add(menus.button("Leave", this::leave));
        next.add(Menus.label("The host takes everybody back to the lobby.", "small"));
        return next;
    }
}
