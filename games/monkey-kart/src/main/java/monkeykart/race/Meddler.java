package monkeykart.race;

import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import monkeykart.track.Surface;
import monkeykart.track.Track;

/**
 * A race that its last driver changes. Shortly after the start, and each time that the leader begins a lap, whoever is last
 * gets three cards. Halfway around it is the turn of the last player who is no computer, unless that one leads. A light moves over them, and the item button takes the one it is on. The card then counts for everybody
 * until the next one is played.
 */
public final class Meddler {

    /** What can happen to the race. */
    public enum Card {
        RAIN("Rain", "Slippery road, and drifts charge faster"),
        MOON("Moon jumps", "High hops, and each boost lifts you off the road"),
        PEELS("Banana rain", "Peels fall from the sky"),
        BUMPERS("Bumpers", "Karts bounce off each other"),
        HOT_ROAD("Hot road", "Every boost lasts twice as long"),
        LANTERNS("Bright lanterns", "Lanterns fill three times as fast"),
        TOPSY("Upside down", "The leader gets the best items");

        public final String label;
        public final String words;

        Card(String label, String words) {
            this.label = label;
            this.words = words;
        }
    }

    /** How many cards there are to choose from. */
    public static final int HAND = 3;
    /** The first cards come so long after the start. */
    private static final float FIRST = 2f;
    /** So long after the leader begins a lap, when everybody has read what is new on the track. */
    private static final float AFTER_NEWS = 2.2f;
    /** How long the light stays on a card. */
    private static final float TURN = 0.9f;
    /** After this time the card counts that the light is on. */
    public static final float PATIENCE = 7f;
    /** An item that is used just now must not play a card. */
    private static final float LOCKED = 0.4f;
    private static final float PEEL_SPACING = 45f;

    static final float RAIN_GRIP = 0.42f;
    static final float RAIN_CHARGE = 1.45f;
    static final float MOON_WEIGHT = 0.55f;
    static final float HOT_BOOST = 2f;
    static final float BRIGHT_LIGHT = 3f;

    private final Race race;
    private final Random random;
    private final List<Card> hand = new ArrayList<>();
    private Kart chooser;
    private Card active;
    /** What counted before that. */
    private Card before;
    /** The steps in which the cards were dealt, and in which one was played. */
    private int dealtAt;
    private int playedAt;
    /** When a computer driver takes a card. */
    private float decision;
    /** There are two rounds of cards in each lap. */
    private int round;
    private float waited;

    Meddler(Race race, long seed) {
        this.race = race;
        random = new Random(seed);
    }

    /** @return who chooses now, or null */
    public Kart chooser() {
        return chooser;
    }

    /** @return the cards to choose from, or none */
    public List<Card> hand() {
        return Collections.unmodifiableList(hand);
    }

    /** @return the number of the card that the light is on */
    public int pointer() {
        return (int) (age() / TURN) % HAND;
    }

    /** @return seconds until the card counts by itself */
    public float timeLeft() {
        return Math.max(0f, PATIENCE - age());
    }

    /** @return the card that counts now, or null */
    public Card active() {
        return active;
    }

    /** @return the card that counts in this step, also when it is one of the past. A card counts from the step after it was played */
    Card rule() {
        return race.tick() > playedAt ? active : before;
    }

    /** @return for how many seconds the cards have been there */
    private float age() {
        return Math.max(0, race.tick() - dealtAt) * Race.STEP;
    }

    /** Writes down what others have to know. */
    public void save(MeddlerState state) {
        state.chooser = chooser == null ? MeddlerState.NONE : chooser.index;
        for (int i = 0; i < HAND; i++) {
            state.hand[i] = i < hand.size() ? hand.get(i).ordinal() : MeddlerState.NONE;
        }
        state.dealtAt = dealtAt;
        state.active = active == null ? MeddlerState.NONE : active.ordinal();
        state.before = before == null ? MeddlerState.NONE : before.ordinal();
        state.playedAt = playedAt;
    }

    /** Takes over what was saved, in a race that runs on another computer. */
    public void load(MeddlerState state) {
        chooser = state.chooser == MeddlerState.NONE ? null : race.karts().get(state.chooser);
        hand.clear();
        for (int card : state.hand) {
            if (card != MeddlerState.NONE) {
                hand.add(cardAt(card));
            }
        }
        if (chooser != null && hand.size() != HAND) {
            throw new IllegalArgumentException(hand.size() + " cards to choose from");
        }
        dealtAt = state.dealtAt;
        active = cardAt(state.active);
        before = cardAt(state.before);
        playedAt = state.playedAt;
    }

    private static Card cardAt(int number) {
        return number == MeddlerState.NONE ? null : Card.values()[number];
    }

    void step(float dt) {
        if (chooser == null) {
            boolean isHalfway = race.standings().get(0).progress > (race.stage() - 0.5f) * race.track().length();
            int now = 2 * race.stage() - (isHalfway ? 0 : 1);
            waited = round < now ? waited + dt : 0f;
            if (waited > AFTER_NEWS && race.clock() > FIRST && !race.isOver()) {
                round = now;
                waited = 0f;
                deal(isHalfway);
            }
            return;
        }
        if (age() >= PATIENCE || race.isComputer(chooser) && age() >= decision) {
            play(hand.get(Math.min(HAND - 1, pointer())));
        }
    }

    /** @return the last kart that still drives, or null. @param isHuman whether to look for one without computer, who does not lead */
    private Kart last(boolean isHuman) {
        for (int i = race.karts().size() - 1; i >= (isHuman ? 1 : 0); i--) {
            Kart kart = race.standings().get(i);
            if (!kart.finished && !(isHuman && race.isComputer(kart))) {
                return kart;
            }
        }
        return null;
    }

    private void deal(boolean isHalfway) {
        chooser = isHalfway ? last(true) : null;
        if (chooser == null) {
            chooser = last(false);
        }
        if (chooser == null) {
            return;
        }
        List<Card> cards = new ArrayList<>(List.of(Card.values()));
        cards.remove(active);
        Collections.shuffle(cards, random);
        hand.addAll(cards.subList(0, HAND));
        dealtAt = race.tick();
        decision = 1.5f + 4f * random.nextFloat();
        race.emit(RaceEvent.Type.CARDS_DEALT, chooser, null, chooser.position, HAND);
    }

    /**
     * Lets the item button play a card. Computers wait for their decision instead.
     *
     * @return whether the kart chooses now, and can't use its item
     */
    boolean control(Kart kart) {
        if (kart != chooser) {
            return false;
        }
        if (kart.input.useItem && age() > LOCKED && !race.isComputer(kart)) {
            play(hand.get(pointer()));
        }
        return true;
    }

    /** Makes a card count from now on. */
    public void play(Card card) {
        Kart meddler = chooser == null ? race.standings().get(race.standings().size() - 1) : chooser;
        chooser = null;
        hand.clear();
        before = rule();
        active = card;
        playedAt = race.tick();
        race.removeDropped();
        race.emit(RaceEvent.Type.CARD_PLAYED, meddler, null, meddler.position, card.ordinal());
        if (card == Card.PEELS) {
            dropPeels(meddler);
        }
    }

    /** Ends what counts now, and the choice. */
    void playNothing() {
        chooser = null;
        hand.clear();
        active = null;
        before = null;
    }

    private void dropPeels(Kart owner) {
        Track track = race.track();
        for (float distance = PEEL_SPACING; distance < track.length() - 20f; distance += PEEL_SPACING) {
            float side = (random.nextFloat() * 2f - 1f) * (track.halfWidth(distance) - 1.2f);
            if (!track.isGap(distance) && track.tileAt(distance, side) == null
                    && race.surface(distance, side, Float.MAX_VALUE) != Surface.NONE) {
                Vector3f place = new Vector3f();
                track.point(distance, side, place);
                place.y = track.roadHeight(distance, side) + 14f + 8f * random.nextFloat();
                race.drop(owner, place, distance);
            }
        }
    }

    /** @return the share of the grip that is left */
    float grip() {
        return rule() == Card.RAIN ? RAIN_GRIP : 1f;
    }

    /** @return how strongly everything falls */
    float weight() {
        return rule() == Card.MOON ? MOON_WEIGHT : 1f;
    }

    /** @return how fast drifts charge */
    float charge() {
        return rule() == Card.RAIN ? RAIN_CHARGE : 1f;
    }

    float boost() {
        return rule() == Card.HOT_ROAD ? HOT_BOOST : 1f;
    }

    float light() {
        return rule() == Card.LANTERNS ? BRIGHT_LIGHT : 1f;
    }
}
