package monkeykart.app;

import com.jme3.network.Server;
import com.jme3.network.discovery.DirectorySettings;
import com.jme3.network.discovery.GameDirectory;
import com.jme3.network.discovery.GameInfo;
import com.jme3.network.discovery.GameListing;
import com.jme3.network.discovery.HostedGame;
import com.jme3.network.discovery.JoinAttempt;
import com.jme3.network.discovery.JoinException;
import com.jme3.network.discovery.QuickMatch;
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
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import monkeykart.online.OnlineGame;
import monkeykart.online.QuickRace;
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
    private static final String MODE = "mode";

    private final Menus menus;
    private final Records records;
    private final List<String> tracks;
    /** Finds races. Null until the first visit, because it talks to the network. */
    private GameDirectory directory;
    /** Whether relays are known, so that players can meet on the internet. */
    private boolean hasRelays;
    private OnlineGame game;
    private HostedGame hosted;
    private JoinAttempt attempt;
    /** Whether these are races with whoever is there, one after the other, and not with friends. */
    private boolean isQuick;
    /** Finds others for them. Null at first, while an earlier race is still being closed. */
    private QuickMatch match;
    /** Whether the group stays as it is, so that nobody looks for another host any more. */
    private boolean isSettled;
    /** For how many seconds others have been there without a race. */
    private float gathered;
    /** Runs the lobby of a quick match on the computer of the host, otherwise null. */
    private QuickRace quickRace;
    private QuickPage quickPage;
    /** For how many seconds the player has been waiting for somebody else. */
    private float waited;
    /** The race that is shown or loading, or null. */
    private Race shownRace;
    /** Why the last game has ended, or null. */
    private String problem;
    /** What the lobby or the list shows, which is only rebuilt when this changes. */
    private String shownState;
    private UiElement list;
    private UiElement players;
    /** The choice between one team and two for the friends in a heist. Null for a guest. */
    private UiElement teams;
    private boolean together;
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

    // ---- quick match

    /** Longer than any honest host takes to begin. */
    private static final float LONGEST_GATHERING = 75f;
    /** Whoever has lost a host has at least so many seconds to find another one. */
    private static final float SECOND_CHANCE = 15f;

    /** Joins others who are waiting, or waits for them. Nobody has to decide anything. */
    void startQuick() {
        close();
        openDirectory();
        isQuick = true;
        waited = 0f;
        gathered = 0f;
        showQuick();
    }

    private void beginMatch() {
        RaceHost.prepareNetwork();
        isSettled = false;
        match = directory.quickMatch(this::openQuickRace,
                new GameInfo(name() + "'s race", 1, OnlineGame.MOST_PLAYERS).with(TRACK, menus.track()));
    }

    private void showQuick() {
        quickPage = new QuickPage(menus, this::raceComputer, this::leave,
                () -> RaceSetup.ONLINE_MODES.indexOf(wish()), this::setWish);
        updateQuickPage();
    }

    /** After a race the same players go on, and those who have been left alone search again. */
    private void showNextQuick() {
        waited = 0f;
        gathered = 0f;
        if (game == null || game.failure() != null || game.players().size() < 2) {
            startQuick();
        } else {
            if (quickRace != null) {
                match.reopen();
                isSettled = false;
            }
            showQuick();
        }
    }

    /** @return what the player wants to race with whoever is there */
    private RaceSetup.Mode wish() {
        return RaceSetup.ONLINE_MODES.stream().filter(mode -> mode.name().equals(records.text("wish", "")))
                .findFirst().orElse(RaceSetup.Mode.RACE);
    }

    private void setWish(int number) {
        records.setText("wish", RaceSetup.ONLINE_MODES.get(number).name());
        if (game != null) {
            game.setWish(wish());
        }
    }

    private void updateQuickPage() {
        if (quickPage != null && quickPage.isOpen()) {
            quickPage.update(game, name(), waited, game == null ? "" : trackName(game.track()));
        }
    }

    /** Called when there is nobody to join, so that others can join this computer. */
    private Server openQuickRace() {
        RaceHost.prepareNetwork();
        Server opened = openServer();
        game = openLobby(opened);
        game.setWish(wish());
        return opened;
    }

    private RaceHost openLobby(Server opened) {
        try {
            return new RaceHost(opened, menus.getApplication().getAssetManager(), name(), menus.driver(),
                    menus.track());
        } catch (RuntimeException e) {
            if (opened.isRunning()) {
                opened.close();
            }
            throw e;
        }
    }

    private void updateMatch(float tpf) {
        QuickMatch.Role role = match.update();
        if (role == QuickMatch.Role.HOST && quickRace == null) {
            hosted = match.getHostedGame();
            chooseLevel();
            quickRace = new QuickRace((RaceHost) game, waited, tracks, System.nanoTime());
        } else if (role == QuickMatch.Role.GUEST && !(game instanceof RaceGuest)) {
            // Two players who both waited have found each other.
            closeGame();
            waited = Math.min(waited, QuickRace.PATIENCE - SECOND_CHANCE);
            gathered = 0f;
            game = new RaceGuest(match.getClient(), menus.getApplication().getAssetManager(), name(), menus.driver());
            game.setWish(wish());
        } else if (role == QuickMatch.Role.SEARCHING && game != null) {
            // The host has gone again.
            closeGame();
            waited = Math.min(waited, QuickRace.PATIENCE - SECOND_CHANCE);
            gathered = 0f;
        } else if (role == QuickMatch.Role.FAILED) {
            LOG.log(Level.WARNING, "Can't look for others", match.getFailure());
            raceComputer();
            return;
        }
        if (quickRace != null) {
            // Also while racing, because it ends the race.
            quickRace.update(tpf);
            waited = quickRace.waited();
            if (quickRace.isGivenUp()) {
                raceComputer();
            }
            return;
        }
        if (game != null && game.race() != null) {
            return;
        }
        // Whoever comes too late for a race does not have to watch it to its end.
        if (game == null || game.players().size() < 2 || game.isRaceOfOthers()) {
            waited += tpf;
        } else {
            gathered += tpf;
        }
        if (waited >= QuickRace.PATIENCE || gathered >= LONGEST_GATHERING) {
            raceComputer();
        }
    }

    private void raceComputer() {
        close();
        records.save();
        menus.raceComputer(wish());
    }

    // ---- races with friends

    /** The page on which to host or to join. */
    void showEntrance() {
        openDirectory();
        directory.startSearch();
        inLobby = false;
        shownState = null;
        untilLook = 0f;
        TextField name = new TextField(ownName());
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
        UiElement content = Menus.page("choice").add(Menus.label("Play with friends", "heading"));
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
                    trackName(track) + modeName(info.get(MODE)) + "  "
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

    /** @return the name of a special race, or nothing for a usual one and one that this game does not have */
    private static String modeName(String mode) {
        return RaceSetup.ONLINE_MODES.stream().filter(each -> each != RaceSetup.Mode.RACE && each.name().equals(mode))
                .map(each -> ", " + each.label).findFirst().orElse("");
    }

    private void back() {
        records.save();
        directory.stopSearch();
        menus.chooseOnlineDriver();
    }

    /** @return the name that the player has chosen, or one that this computer keeps until then */
    private String ownName() {
        String name = records.text("name", "");
        if (name.isBlank()) {
            name = "Monkey " + (10 + new Random().nextInt(990));
            records.setText("name", name);
        }
        return name;
    }

    /** @return whether these are races with whoever is there, one after the other */
    boolean isQuick() {
        return isQuick;
    }

    private String name() {
        return OnlineGame.cleanName(ownName());
    }

    private void host() {
        records.save();
        directory.stopSearch();
        RaceHost.prepareNetwork();
        try {
            Server server = openServer();
            game = openLobby(server);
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

    private static Server openServer() {
        TransportSettings settings = new TransportSettings();
        // Somebody more, to tell that the race is full.
        settings.setMaxConnections(OnlineGame.MOST_PLAYERS + 4);
        return UdpNetwork.createServer(OnlineGame.GAME, OnlineGame.VERSION, 0, settings);
    }

    /** @return what others see of this race in the list */
    private GameInfo info() {
        GameInfo info = new GameInfo(name() + "'s race", game.players().size(), OnlineGame.MOST_PLAYERS)
                .with(TRACK, game.track()).with(MODE, game.mode().name());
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
            List<String> names = new ArrayList<>();
            RaceSetup.ONLINE_MODES.forEach(mode -> names.add(mode.label));
            teams = menus.segments(List.of("Two teams", "One team"), together ? 1 : 0, number -> {
                together = number == 1;
                host.chooseMode(host.mode(), together);
            });
            // As wide as the tracks, so that it needs one line.
            notice.css("width: 443sp");
            facts.add(menus.segments(names, RaceSetup.ONLINE_MODES.indexOf(host.mode()),
                    number -> host.chooseMode(RaceSetup.ONLINE_MODES.get(number), together)), teams, list,
                    menus.levels(this::chooseLevel));
        } else {
            teams = null;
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
        int left = (int) Math.ceil(game.untilStart());
        state.append(left).append(game.track()).append(game.mode()).append(game.isTogether()).append(game.difficulty()).append(game.isRaceOfOthers()).append(game.self());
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
            players.add(playerLine(i, taken ? all.get(i).name() : "free, or the computer",
                    taken ? all.get(i).driver().label.split(" ")[0] : "", taken, i == game.self()));
        }
        boolean isHost = game instanceof RaceHost;
        boolean isHeist = game.mode() == RaceSetup.Mode.HEIST;
        String about = isHeist && game.isTogether() ? game.mode().label + " in one team"
                : isHeist ? game.mode().label + " in two teams" : game.mode().label;
        choice.setText(isHost ? "What to race" : trackName(game.track()) + ", " + about + ", "
                + Menus.levelName(game.difficulty()));
        if (teams != null) {
            teams.css(isHeist && RaceSetup.canBeTogether(all.size()) ? "display: flex" : "display: none");
        }
        notice.setText(isHost ? invitation()
                : game.isRaceOfOthers() ? "The others are racing. You are part of the next race."
                : left >= 0 ? "The race starts in " + left + " s." : "The host starts the race.");
    }

    /** @return a line of the list of players. @param note a word or two at the end */
    static UiElement playerLine(int number, String name, String note, boolean isTaken, boolean isOwn) {
        UiElement line = new UiElement().addClass("line").add(Menus.label(number + 1 + ".", "rank"),
                Menus.label(name, "name", isTaken ? "taken" : "small"), Menus.label(note, "small"));
        return isOwn ? line.addClass("player") : line;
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

    /** Goes back to where the player came from. The others have to leave as well if this player hosts. */
    void leave() {
        boolean wasRacing = shownRace != null;
        Runnable next = !isQuick ? this::showEntrance : problem != null ? this::showEnd : menus::showTitle;
        close();
        if (wasRacing) {
            menus.backToMenu(next);
        } else {
            next.run();
        }
    }

    /** Tells why a quick match is over. */
    private void showEnd() {
        Button again = menus.button("Find another race", this::startQuick);
        again.addClass("primary");
        UiElement content = Menus.panel().add(Menus.label("The race is over", "heading"), Menus.label(problem, "wrap"),
                Menus.row(menus.button("Menu", menus::showTitle), again));
        problem = null;
        menus.open(Menus.page("shade").add(content), menus::showTitle, again);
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
        isQuick = false;
        if (match != null) {
            match.close();
            match = null;
        }
        closeGame();
    }

    private void closeGame() {
        quickRace = null;
        if (hosted != null) {
            hosted.close();
            hosted = null;
        }
        if (game != null) {
            game.close();
            game = null;
        }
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
        if (isQuick) {
            if (match != null) {
                updateMatch(tpf);
            } else if (!RaceHost.isClosing()) {
                beginMatch();
            } else {
                waited += tpf;
            }
            updateQuickPage();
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
        if (game.failure() != null && isQuick && game.race() == null && shownRace == null) {
            // The match finds somebody else, but only as long as it has not ended.
            if (isSettled) {
                startQuick();
            }
            return;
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
                if (match != null) {
                    // Now, and not after loading, so that nobody else comes and the group stays together.
                    match.settle();
                    isSettled = true;
                }
                menus.start(() -> game.race() == null ? null : new RaceState(game, records, menus.controls()));
            } else {
                menus.backToMenu(!isQuick ? this::showLobby : this::showNextQuick);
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
        if (game instanceof RaceHost && !isQuick) {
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
        if (isQuick) {
            next.add(menus.button("Leave", this::leave));
            next.add(Menus.label("The next race starts soon.", "small"));
            return next;
        }
        if (game instanceof RaceHost) {
            next.add(menus.button("Back to the lobby", ((RaceHost) game)::endRace).addClass("primary"));
            return next;
        }
        next.add(menus.button("Leave", this::leave));
        next.add(Menus.label("The host takes everybody back to the lobby.", "small"));
        return next;
    }
}
