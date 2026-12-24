package monkeykart.race;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import java.util.EnumMap;
import java.util.Map;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class RaceTest {

    static Track load(String name) {
        DesktopAssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        return (Track) assets.loadAsset("Tracks/" + name + ".track");
    }

    private static Race running(int karts) {
        Race race = new Race(load("LagoonLoop"), 1);
        for (int i = 0; i < karts; i++) {
            race.addKart(KartStats.BALANCED, Ability.LANTERN_WINGS);
        }
        while (!race.isRunning()) {
            race.step();
        }
        return race;
    }

    private static void run(Race race, float seconds) {
        for (int i = 0; i < seconds / Race.STEP; i++) {
            race.step();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void computerDriversFinishTheRace(String name) {
        Track track = load(name);
        for (long seed = 1; seed <= 6; seed++) {
            Race race = new Race(track, seed);
            Ability[] abilities = Ability.values();
            for (int i = 0; i < 8; i++) {
                Ability ability = abilities[(int) (i + seed) % abilities.length];
                race.addComputer(race.addKart(KartStats.BALANCED, ability), 0.3f + i * 0.1f);
            }
            Map<RaceEvent.Type, Integer> seen = new EnumMap<>(RaceEvent.Type.class);
            float limit = track.definition().laps * track.length() / 13f;
            int opened = 0;
            while (!race.isOver() && race.clock() < limit) {
                race.step();
                opened |= race.openRoads();
                for (RaceEvent event : race.events()) {
                    seen.merge(event.type, 1, Integer::sum);
                }
                race.clearEvents();
            }
            for (int r = 1; r <= track.sideRoadCount(); r++) {
                assertTrue((opened >> r - 1 & 1) == 1, "side road " + r + " never opened");
            }
            StringBuilder report = new StringBuilder(name + " " + track.length() + " m, seed " + seed + ": " + seen);
            for (Kart kart : race.standings()) {
                report.append(String.format("%n%d. kart %d %.1f s, best lap %.1f, progress %.0f",
                        kart.rank, kart.index, kart.finishTime, kart.bestLap, kart.progress));
            }
            assertTrue(race.isOver(), report.toString());
            assertTrue(seen.getOrDefault(RaceEvent.Type.FELL, 0) < 24, report.toString());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void sameSeedGivesTheSameRace(String name) {
        String[] ends = new String[2];
        for (int run = 0; run < 2; run++) {
            Race race = new Race(load(name), 42);
            Ability[] abilities = Ability.values();
            for (int i = 0; i < 8; i++) {
                race.addComputer(race.addKart(KartStats.BALANCED, abilities[i]), 0.3f + 0.08f * i);
            }
            // Into the third lap, when all side roads were open.
            run(race, 110f);
            assertEquals(3, race.stage());
            StringBuilder end = new StringBuilder();
            for (Kart kart : race.karts()) {
                end.append(kart.progress).append(' ').append(kart.position).append(kart.lantern).append('\n');
            }
            ends[run] = end.toString();
        }
        assertEquals(ends[0], ends[1]);
    }

    @Test
    void timeTrialHasNoBoxesAndEndsAlone() {
        Race race = new Race(load("LagoonLoop"), 1, false);
        Kart kart = race.addKart(KartStats.BALANCED, Ability.ACORN_COPTER);
        race.addComputer(kart, 0.7f);
        float laps = 0f;
        while (!kart.finished && race.clock() < 300f) {
            float before = kart.lastLap;
            race.step();
            laps += kart.lastLap == before ? 0f : kart.lastLap;
        }
        assertTrue(race.boxes().isEmpty());
        assertTrue(kart.finished);
        assertEquals(kart.finishTime, laps, 0.05f, "the laps make up the whole time");
        run(race, 5f);
    }

    /** Two karts beside each other along the track, one of them on the side road. */
    @ParameterizedTest
    @EnumSource(value = Ability.class, names = {"TAIL_HOOK", "HAT_TRICK", "SNATCH"})
    void abilitiesDoNotReachAcrossRoads(Ability ability) {
        Race race = pair(ability);
        Track track = race.track();
        Kart kart = race.karts().get(0);
        Kart other = race.karts().get(1);
        race.give(other, ItemType.COCONUT);
        float farthest = 0f;
        for (float part = 0.05f; part < 1f; part += 0.05f) {
            float distance = track.at(1, part);
            other.placeAt(track, distance, 0f);
            kart.placeAt(track, track.mainDistance(distance) - 10f, 0f);
            float apart = kart.position.distance(other.position);
            farthest = Math.max(farthest, apart);
            if (ability == Ability.TAIL_HOOK || apart > 36f) {
                assertNull(race.targetOf(kart), apart + " m apart");
            }
        }
        assertTrue(farthest > 30f, "the roads are only " + farthest + " m apart");
    }

    @Test
    void ropeIsLongEnoughForItsReach() {
        Race race = pair(Ability.TAIL_HOOK);
        Kart front = race.karts().get(1);
        front.placeAt(race.track(), 48f, 0f);
        front.progress = 48f;
        front.forward(front.velocity).multLocal(22f);
        race.useAbility(race.karts().get(0));
        run(race, 3.8f);
        assertTrue(race.karts().get(0).progress > front.progress - 1.5f,
                front.progress - race.karts().get(0).progress + " m missing");
        assertTrue(race.karts().get(0).boostTime > 0f);
    }

    @Test
    void ownerDrivesOverTheQuickFix() {
        Race race = pair(Ability.QUICK_FIX);
        Kart kart = race.karts().get(0);
        race.useAbility(kart);
        run(race, 1f);
        assertTrue(race.events().stream().anyMatch(e -> e.type == RaceEvent.Type.GADGET_USED && e.kart == kart));
    }

    @Test
    void quickFixNeedsGround() {
        Race race = pair(Ability.QUICK_FIX);
        Track track = race.track();
        Kart kart = race.karts().get(0);
        kart.placeAt(track, track.definition().gaps.get(0).from * track.length() - 8f, 0f);
        kart.progress = kart.place.distance;
        race.useAbility(kart);
        run(race, 0.05f);
        assertTrue(race.gadgets().isEmpty());
        assertEquals(1f, kart.lantern);
    }

    @Test
    void drumGivesItsVictimNoLandingBoost() {
        Race race = pair(Ability.CHEST_DRUM);
        Kart kart = race.karts().get(0);
        Kart victim = race.karts().get(1);
        victim.position.y += 12f;
        victim.grounded = false;
        run(race, 1.8f);
        assertTrue(victim.grounded);
        victim.boostTime = 0f;
        victim.lantern = 0f;
        victim.placeAt(race.track(), kart.place.distance + 6f, 0f);
        race.clearEvents();
        race.useAbility(kart);
        run(race, 1f);
        assertTrue(race.events().stream().anyMatch(e -> e.type == RaceEvent.Type.LAND && e.kart == victim));
        assertEquals(0f, victim.boostTime);
    }

    @Test
    void nobodyMovesBeforeTheStartSignal() {
        Race race = new Race(load("LagoonLoop"), 1);
        Kart kart = race.addKart(KartStats.BALANCED, Ability.LANTERN_WINGS);
        kart.input.throttle = 1f;
        run(race, 3.5f);
        assertFalse(race.isRunning());
        assertEquals(0f, kart.speed(), 0.01f);
    }

    @Test
    void kartReachesItsTopSpeedAndBrakes() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        kart.input.throttle = 1f;
        run(race, 3.5f);
        assertEquals(Kart.TOP_SPEED, kart.speed(), 1.5f);
        kart.input.throttle = 0f;
        kart.input.brake = 1f;
        run(race, 0.85f);
        assertTrue(kart.speed() < 1f);
    }

    @Test
    void steeringRightTurnsRight() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        kart.input.throttle = 1f;
        run(race, 1f);
        float side = kart.place.side;
        kart.input.steer = 1f;
        run(race, 0.6f);
        assertTrue(kart.place.side > side + 1f, "moved from " + side + " to " + kart.place.side);
    }

    @Test
    void longDriftEarnsABoost() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        // On the left edge of the long straight, for room to drift to the right.
        kart.placeAt(race.track(), race.track().length() - 40f, -7.5f);
        kart.input.throttle = 1f;
        run(race, 2.2f);
        kart.input.steer = 1f;
        kart.input.drift = true;
        run(race, 0.1f);
        assertEquals(1, kart.driftDirection);
        // Counter-steering keeps the drift on the straight long enough.
        kart.input.steer = -1f;
        run(race, 1.6f);
        assertTrue(kart.driftLevel() >= 1, "after " + kart.driftTime + " s, " + kart.place.side
                + " m from the middle, direction " + kart.driftDirection + ", speed " + kart.speed());
        kart.input.drift = false;
        run(race, 0.05f);
        assertTrue(kart.boostTime > 0f);
    }

    @Test
    void slowJumpsEndInARescueAndThenSucceed() {
        for (float speed = 0f; speed <= 26f; speed += 1f) {
            Race race = running(1);
            Track track = race.track();
            Kart kart = race.karts().get(0);
            TrackDefinition.Ramp ramp = track.definition().ramps.get(0);
            float start = ramp.at * track.length();
            kart.placeAt(track, start, 0f);
            kart.progress = start;
            track.direction(start, kart.velocity).multLocal(speed);
            race.addComputer(kart, 0.3f);
            run(race, 14f);
            assertTrue(kart.progress > start + 40f, "from " + speed + " m/s to " + (kart.progress - start));
            long falls = race.events().stream().filter(e -> e.type == RaceEvent.Type.FELL).count();
            assertTrue(falls <= 1, falls + " falls from " + speed + " m/s");
            float drift = track.ahead(track.wrap(kart.progress), kart.place.distance);
            assertEquals(0f, drift, 0.5f, "progress must match the place on the track");
        }
    }

    @Test
    void sideOfARampIsAWall() {
        for (float speed = 5f; speed <= 25f; speed += 5f) {
            for (float along = 5f; along < 11f; along += 2f) {
                Race race = running(1);
                Track track = race.track();
                Kart kart = race.karts().get(0);
                TrackDefinition.Ramp ramp = track.definition().ramps.get(0);
                float distance = ramp.at * track.length() + along;
                kart.placeAt(track, distance, ramp.width / 2f + 0.9f);
                kart.yaw += 0.6f;
                kart.forward(kart.velocity).multLocal(speed);
                float highest = 0f;
                for (int i = 0; i < 60; i++) {
                    race.step();
                    highest = Math.max(highest, kart.position.y
                            - track.roadHeight(kart.place.distance, kart.place.side));
                }
                assertTrue(highest < 2.8f, highest + " m high at " + speed + " m/s, " + along + " m along");
            }
        }
    }

    @Test
    void peelSpinsOutAFollower() {
        Race race = running(2);
        Kart front = race.karts().get(0);
        Kart behind = race.karts().get(1);
        behind.placeAt(race.track(), front.place.distance - 14f, front.place.side);
        race.give(front, ItemType.BANANA_PEEL);
        front.input.useItem = true;
        front.input.throttle = 1f;
        run(race, 0.1f);
        assertNull(front.item);
        assertEquals(1, race.projectiles().size());
        behind.input.throttle = 1f;
        run(race, 1.6f);
        assertTrue(behind.spinTime > 0f);
        assertEquals(0f, front.spinTime);
        assertTrue(race.projectiles().isEmpty());
    }

    @Test
    void shieldTakesOneHit() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        race.give(kart, ItemType.LEAF_SHIELD);
        kart.input.useItem = true;
        run(race, 0.05f);
        assertTrue(kart.shield);
        assertFalse(kart.hit(race));
        assertFalse(kart.shield);
        run(race, 1f);
        assertTrue(kart.hit(race));
    }

    @Test
    void parrotReachesTheKartAhead() {
        Race race = running(2);
        Kart leader = race.karts().get(0);
        Kart chaser = race.karts().get(1);
        leader.placeAt(race.track(), 220f, 0f);
        leader.progress = 220f;
        run(race, 0.05f);
        race.give(chaser, ItemType.PARROT);
        chaser.input.useItem = true;
        run(race, 9f);
        boolean hit = race.events().stream()
                .anyMatch(e -> e.type == RaceEvent.Type.SPIN_OUT && e.kart == leader);
        assertTrue(hit);
    }

    /** Two karts on the straight, the first 15 m behind the second, both at speed. */
    private static Race pair(Ability ability) {
        Race race = new Race(load("LagoonLoop"), 1);
        race.addKart(KartStats.BALANCED, ability);
        race.addKart(KartStats.BALANCED, ability);
        while (!race.isRunning()) {
            race.step();
        }
        for (int i = 0; i < 2; i++) {
            Kart kart = race.karts().get(i);
            kart.placeAt(race.track(), 10f + 15f * i, 0f);
            kart.progress = 10f + 15f * i;
            kart.forward(kart.velocity).multLocal(22f);
            kart.input.throttle = 1f;
        }
        return race;
    }

    @ParameterizedTest
    @EnumSource(Ability.class)
    void everyAbilityStartsAndEnds(Ability ability) {
        Race race = pair(ability);
        Kart kart = race.karts().get(0);
        race.give(race.karts().get(1), ItemType.COCONUT);
        kart.input.useAbility = true;
        run(race, 0.02f);
        assertFalse(race.events().stream().anyMatch(e -> e.type == RaceEvent.Type.ABILITY_USED), "needs a lantern");
        race.useAbility(kart);
        assertTrue(race.events().stream().anyMatch(e -> e.type == RaceEvent.Type.ABILITY_USED));
        assertEquals(0f, kart.lantern);
        run(race, ability.seconds + 1.5f);
        assertEquals(0f, kart.abilityTime);
        assertTrue(kart.grounded);
        assertNull(kart.hooked);
        assertEquals(0f, race.track().ahead(race.track().wrap(kart.progress), kart.place.distance), 0.5f);
    }

    @Test
    void hookPullsPastTheKartAhead() {
        Race race = pair(Ability.TAIL_HOOK);
        race.useAbility(race.karts().get(0));
        run(race, 2.6f);
        assertTrue(race.karts().get(0).progress > race.karts().get(1).progress);
    }

    @Test
    void hatTrickTradesPlaces() {
        Race race = pair(Ability.HAT_TRICK);
        run(race, 0.1f);
        assertEquals(2, race.karts().get(0).rank);
        race.useAbility(race.karts().get(0));
        run(race, 0.1f);
        assertEquals(1, race.karts().get(0).rank);
        assertEquals(15f, race.karts().get(0).progress - race.karts().get(1).progress, 2f);
    }

    @Test
    void wingsCrossTheGapWithoutTheRamp() {
        Race race = running(1);
        Track track = race.track();
        Kart kart = race.karts().get(0);
        float gap = track.definition().gaps.get(0).from * track.length();
        kart.placeAt(track, gap - 25f, -7.6f);
        kart.progress = gap - 25f;
        kart.forward(kart.velocity).multLocal(20f);
        kart.input.throttle = 1f;
        race.useAbility(kart);
        run(race, 1.9f);
        assertFalse(track.isGap(kart.place.distance));
        assertTrue(kart.progress > gap && kart.position.y > track.height(kart.place.distance, 0f) + 1f);
        assertTrue(race.events().stream().noneMatch(e -> e.type == RaceEvent.Type.FELL));
    }

    @Test
    void balloonThrowsACoconutBack() {
        Race race = pair(Ability.NOSE_BALLOON);
        Kart front = race.karts().get(1);
        front.placeAt(race.track(), 17f, 0f);
        front.forward(front.velocity).multLocal(22f);
        race.useAbility(front);
        race.give(race.karts().get(0), ItemType.COCONUT);
        race.karts().get(0).input.useItem = true;
        run(race, 2.5f);
        assertTrue(race.events().stream().noneMatch(e -> e.type == RaceEvent.Type.SPIN_OUT && e.kart == front));
        assertTrue(race.events().stream().anyMatch(e -> e.type == RaceEvent.Type.SPIN_OUT
                && e.kart == race.karts().get(0)));
    }

    @Test
    void goodDrivingFillsTheLantern() {
        Race race = running(1);
        Kart kart = race.karts().get(0);
        for (int i = 0; i < 20; i++) {
            kart.light(race, 0.05f);
        }
        assertEquals(1f, kart.lantern);
        assertEquals(1, race.events().stream().filter(e -> e.type == RaceEvent.Type.ABILITY_READY).count());
    }

    @Test
    void everyRollPicksAnItem() {
        for (float standing = 0f; standing <= 1f; standing += 0.25f) {
            for (float roll = 0f; roll < 1f; roll += 0.01f) {
                assertNotNull(ItemType.pick(standing, roll));
            }
        }
    }
}
