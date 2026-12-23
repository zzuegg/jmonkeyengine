package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.Vector3f;
import java.util.List;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import monkeykart.track.TrackPosition;
import org.junit.jupiter.api.Test;

/** The items that need more than one kart: the parcel, the echo and the gum. */
class ItemTest {

    private static final Track TRACK = track();

    private static Track track() {
        DesktopAssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        return (Track) assets.loadAsset("Tracks/LagoonLoop.track");
    }

    /** Karts in a row on the straight, the first one in front, all at speed. */
    private static Race row(int count, float apart) {
        Race race = new Race(TRACK, 1L, false);
        for (int i = 0; i < count; i++) {
            race.addKart(KartStats.BALANCED, Ability.CHEST_DRUM);
        }
        while (race.clock() < 0.05f) {
            race.step();
        }
        for (int i = 0; i < count; i++) {
            Kart kart = race.karts().get(i);
            race.moveTo(kart, 90f - i * apart, 0f);
            kart.input.throttle = 1f;
        }
        race.step();
        race.clearEvents();
        return race;
    }

    private static void run(Race race, float seconds) {
        float end = race.clock() + seconds;
        while (race.clock() < end) {
            race.step();
        }
    }

    private static void use(Race race, Kart kart, ItemType item) {
        race.give(kart, item);
        kart.input.useItem = true;
        race.step();
    }

    private static boolean happened(Race race, RaceEvent.Type type, Kart kart) {
        return race.events().stream().anyMatch(e -> e.type == type && e.kart == kart);
    }

    @Test
    void parcelFliesToTheLeaderAndBurstsThere() {
        Race race = row(3, 25f);
        Kart leader = race.karts().get(0);
        use(race, race.karts().get(2), ItemType.TICKING_PARCEL);
        assertSame(leader, race.parcel().holder);
        assertFalse(race.parcel().isDelivered());
        run(race, Parcel.FLIGHT + 0.1f);
        assertTrue(race.parcel().isDelivered());
        assertEquals(Parcel.FUSE, race.parcel().fuse, 0.2f);
        race.parcel().fuse = 0.05f;
        race.moveTo(race.karts().get(1), leader.place.distance - Parcel.REACH - 2f, leader.place.side);
        run(race, 0.1f);
        assertNull(race.parcel());
        assertTrue(happened(race, RaceEvent.Type.SPIN_OUT, leader));
        assertFalse(happened(race, RaceEvent.Type.SPIN_OUT, race.karts().get(1)));
    }

    @Test
    void parcelChangesHandsByTouchAndHitsWhoIsNear() {
        Race race = row(3, 30f);
        Kart leader = race.karts().get(0);
        Kart second = race.karts().get(1);
        use(race, race.karts().get(2), ItemType.TICKING_PARCEL);
        run(race, Parcel.FLIGHT + 0.1f);
        float fuse = race.parcel().fuse;
        race.moveTo(second, leader.place.distance - 1.2f, leader.place.side);
        race.step();
        assertSame(second, race.parcel().holder);
        run(race, 0.3f);
        assertSame(second, race.parcel().holder, "not back at once");
        assertTrue(race.parcel().fuse < fuse);

        race.parcel().fuse = 0.05f;
        race.moveTo(leader, second.place.distance + 4f, second.place.side);
        run(race, 0.1f);
        assertTrue(happened(race, RaceEvent.Type.SPIN_OUT, leader));
        assertTrue(happened(race, RaceEvent.Type.SPIN_OUT, second));
        assertFalse(happened(race, RaceEvent.Type.SPIN_OUT, race.karts().get(2)));
    }

    @Test
    void onlyOneParcelAtATime() {
        Race race = row(3, 25f);
        use(race, race.karts().get(2), ItemType.TICKING_PARCEL);
        Parcel first = race.parcel();
        use(race, race.karts().get(1), ItemType.TICKING_PARCEL);
        assertSame(first, race.parcel());
        assertEquals(ItemType.TICKING_PARCEL, race.karts().get(1).item);
    }

    @Test
    void echoDrivesBackAlongTheLineAndHitsWhoFollowsIt() {
        Race race = row(3, 45f);
        run(race, 2.5f);
        Kart owner = race.karts().get(0);
        Kart follower = race.karts().get(1);
        Kart aside = race.karts().get(2);
        use(race, owner, ItemType.ECHO_MASK);
        Projectile echo = race.projectiles().get(0);
        // One waits on the line that the owner took more than a second ago, the other beside it.
        int sample = 18 * RecentPath.SIZE;
        TrackPosition line = new TrackPosition();
        TRACK.locate(new Vector3f(echo.path[sample], echo.path[sample + 1], echo.path[sample + 2]),
                owner.place.distance - 25f, line);
        for (Kart kart : List.of(follower, aside)) {
            race.moveTo(kart, line.distance, line.side + (kart == aside ? 3f : 0f));
            kart.velocity.zero();
            kart.input.throttle = 0f;
        }
        float start = echo.place.distance;
        run(race, 0.5f);
        assertTrue(TRACK.ahead(start, echo.place.distance) < -5f);
        run(race, 1.5f);
        assertTrue(happened(race, RaceEvent.Type.SPIN_OUT, follower));
        assertFalse(happened(race, RaceEvent.Type.SPIN_OUT, aside));
        assertFalse(happened(race, RaceEvent.Type.SPIN_OUT, owner));
        assertTrue(race.projectiles().isEmpty());
    }

    @Test
    void echoEndsWhereTheRecordingBegins() {
        Race race = row(1, 0f);
        run(race, 1.5f);
        use(race, race.karts().get(0), ItemType.ECHO_MASK);
        assertEquals(1, race.projectiles().size());
        run(race, 2.5f);
        assertTrue(race.projectiles().isEmpty());
    }

    @Test
    void gumPullsTheOneBehindAndHoldsTheOneInFront() {
        Race tied = row(2, 22f);
        use(tied, tied.karts().get(1), ItemType.STICKY_GUM);
        Race free = row(2, 22f);
        run(tied, 2f);
        run(free, 2f);
        assertSame(tied.karts().get(0), tied.karts().get(1).gummed);
        assertTrue(tied.karts().get(1).progress > free.karts().get(1).progress + 2f);
        assertTrue(tied.karts().get(0).progress < free.karts().get(0).progress - 1f);
        run(tied, 4f);
        assertNull(tied.karts().get(0).gummed);
        assertNull(tied.karts().get(1).gummed);
        assertTrue(happened(tied, RaceEvent.Type.GUM_TORN, tied.karts().get(0))
                || happened(tied, RaceEvent.Type.GUM_TORN, tied.karts().get(1)));
    }

    @Test
    void gumSharesBoostsAndSpins() {
        Race race = row(2, 15f);
        Kart front = race.karts().get(0);
        Kart behind = race.karts().get(1);
        use(race, behind, ItemType.STICKY_GUM);
        front.boost(race, 1f);
        assertEquals(1f, behind.boostTime);
        behind.hit(race);
        assertTrue(front.spinTime > 0f);
    }

    @Test
    void gumNeedsSomebodyNear() {
        Race race = row(1, 0f);
        Kart kart = race.karts().get(0);
        use(race, kart, ItemType.STICKY_GUM);
        assertEquals(ItemType.STICKY_GUM, kart.item);
        assertTrue(happened(race, RaceEvent.Type.ABILITY_REFUSED, kart));
    }
}
