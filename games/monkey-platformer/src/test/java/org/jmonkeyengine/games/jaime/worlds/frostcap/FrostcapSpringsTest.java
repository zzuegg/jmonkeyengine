package org.jmonkeyengine.games.jaime.worlds.frostcap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import java.util.List;
import java.util.stream.Collectors;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.world.Level;
import org.junit.jupiter.api.Test;

/** Plays the real level: every lantern and chime can be reached, and those that are riddles only by solving them. */
class FrostcapSpringsTest {

    private static final String BALL = "wait .5; scoop; drop; ";

    private final HeadlessRun run = new HeadlessRun("FrostcapSprings");
    private final PlayerBody player = run.getSession().getPlayer();
    private final FrostRules rules = (FrostRules) run.getSession().getRules();

    private void play(float x, float y, float z, String plan) {
        player.place(new Vector3f(x, y, z), 0);
        assertTrue(run.play(plan, 160), () -> "stuck at " + player.getPosition() + " after " + run.getSeconds() + " s");
    }

    private boolean has(String lantern) {
        return run.getSession().getLanterns().contains(lantern);
    }

    private void assertChime() {
        assertEquals(1, run.getSession().getQuests().getDone("chimes"), () -> "no chime at " + player.getPosition());
    }

    private List<Level.Marker> markers(String kind) {
        return run.getSession().getLevel().getMarkers().stream().filter(m -> m.kind().equals(kind)).toList();
    }

    @Test
    void theLevelHasAllThatAWorldNeeds() {
        assertEquals(9, markers("lantern").size());
        assertEquals(9, markers("lantern").stream().map(m -> m.text("name", "")).collect(Collectors.toSet()).size());
        assertEquals(5, markers("chime").size());
        assertTrue(markers("mango").size() >= 100);
        assertTrue(markers("light").size() < 8, "more lights than one pass can draw");
    }

    @Test
    void theWayUpToThePeakLeadsThroughTheWallOfIce() {
        play(0, 1.8f, 84, "go 0 66; go 0 52; " + BALL + "grow 1.15 -8 36 8 54; push 0 30; push 0 21; push -4 5; go 5 10.5; go 17 6; go 29 12; "
                + "go 38 14; go 41 7; go 43 0; go 52 -10; go 53.5 -22; go 55 -32; go 48.5 -41; go 42 -50; go 32 -55; go 23 -60; go 9 -62");
        assertTrue(player.getPosition().y > 33, () -> "only at " + player.getPosition());
    }

    @Test
    void aSmallBallDoesNotBreakTheWallOfIce() {
        player.place(new Vector3f(0, 5.1f, 30), 0);
        run.play(BALL + "push 0 21", 14);
        assertFalse(rules.getIces().get(0).isRemoved());
    }

    @Test
    void theWallOfIceBurstsIntoShardsThatVanish() {
        play(0, 5.1f, 40, BALL + "grow 1.15 -8 34 8 48; push 0 30; push 0 21");
        assertTrue(rules.getIces().get(0).isRemoved());
        assertTrue(run.getSession().getEntities().stream().anyMatch(Shards.class::isInstance));
        run.play("wait 3", 4);
        assertFalse(run.getSession().getEntities().stream().anyMatch(Shards.class::isInstance));
    }

    @Test
    void twoPluggedHolesBlowHimToTheSteamLedge() {
        play(-40, 8.1f, 40, BALL + "grow .85 -53 37 -41 44; push -54 47; wait 1; go -46 42; " + BALL
                + "grow .85 -52 35 -40 42; push -38 47; wait 1; go -46 36; go -46 31; rise 15.4 -46 25; go -48 20");
        assertTrue(has("steam"));
    }

    @Test
    void withoutPlugsTheSteamIsTooWeak() {
        player.place(new Vector3f(-46, 8.1f, 36), 0);
        assertFalse(run.play("go -46 31; rise 15.4 -46 25", 16));
    }

    @Test
    void aBallThatMeltsThroughTheGatePlugsTheHoleInTheGrotto() {
        play(12, 5.1f, 46, BALL + "grow 1.05 4 38 18 54; push 25 46; push 40 46; push 50.5 39; wait 1; go 50.5 48; go 50.5 53; rise 13 58 50; go 59 46");
        assertTrue(has("gate"));
    }

    @Test
    void aBigBallCarriesHimOverTheBoilingLakeAndTheSteamBringsHimOut() {
        play(0, 7.1f, 6, BALL + "grow 1.75 -16 1 16 11; push 0 -1.5; mount; ride 0 -31; off 0 -35; go -8 -40; go 0 -38.5; rise 35 0 -53");
        assertTrue(has("lake"));
        assertEquals(PlayerBody.MAX_HEALTH, player.getHealth());
        assertTrue(player.getPosition().y > 32, () -> "still at " + player.getPosition());
    }

    @Test
    void aBiggerBallSwallowsAllThreeImps() {
        play(42, 15.1f, 0, BALL + "grow 1.0 38 -10 46 1; hunt imps; go 57 -2");
        assertTrue(has("imps"));
    }

    @Test
    void aSnowMonkeyThrowsHimToTheLedge() {
        play(-45, 14.1f, -2, BALL + "grow .95 -52 -14 -38 0; push -46 -18.5; scoop; wait .3; stack; wait .5; up -46 -25; go -46 -27.5");
        assertTrue(has("friend"));
    }

    @Test
    void aFanBlowsTheGiantsHorn() {
        play(8, 34.1f, -62, "go 5 -59.7; wear QUICK_FIX; press; press; wait 4; go 8 -59; go 8 -64; go 5 -67");
        assertTrue(has("horn"));
    }

    @Test
    void theHornIsForLater() {
        play(8, 34.1f, -62, "go 5 -59.7; use; wait 4; go 8 -59; go 8 -64; go 5 -67");
        assertFalse(has("horn"));
    }

    @Test
    void whoRushesOnTheStripesBeatsDash() {
        play(-7, 34.1f, -67, "race; go -8 78");
        assertTrue(rules.getRace().isWon());
        assertTrue(has("race"));
    }

    @Test
    void withoutTheStripesDashWins() {
        play(-7, 34.1f, -67, "race slow; go -8 78");
        assertFalse(rules.getRace().isWon());
        assertFalse(has("race"));
    }

    @Test
    void aHopAtNormalSpeedClearsEveryBall() {
        play(-7, 34.1f, -67, "race bump");
        assertTrue(rules.getRace().getHits() >= 5, () -> "he aims badly, only " + rules.getRace().getHits() + " hits");
        play(-7, 34.1f, -67, "wait 1; race hop");
        assertEquals(0, rules.getRace().getHits());
    }

    @Test
    void whoReturnsToTheCheckpointLeavesTheRace() {
        player.place(new Vector3f(-7, 34.1f, -67), 0);
        run.play("race", 8);
        assertTrue(rules.getRace().isRunning());
        run.getSession().returnToCheckpoint();
        Vector3f woken = player.getPosition().clone();
        run.play("wait 1", 2);
        assertFalse(rules.getRace().isRunning());
        assertTrue(player.getPosition().distance(woken) < 1, () -> "dragged to " + player.getPosition());
        play(-7, 34.1f, -67, "wait .5; race");
        assertTrue(rules.getRace().isWon());
    }

    @Test
    void theExplanationOfStripeRushStaysOnTheScreen() {
        HeadlessRun first = new HeadlessRun("FrostcapSprings", new Progress());
        first.getSession().getPlayer().place(new Vector3f(-7, 34.1f, -67), 0);
        assertTrue(first.play("race; wait 2", 80));
        assertEquals("STRIPE_RUSH", first.getMessages().get(first.getMessages().size() - 1));
    }

    @Test
    void theTraysAreBackAtTheTopForAnotherRace() {
        play(-7, 34.1f, -67, "race slow; at 0 5.1 48; wait 1; at -7 34.1 -67; wait .5; race");
        assertTrue(rules.getRace().isWon());
    }

    @Test
    void theChimeOnThePillarNeedsASnowMonkey() {
        play(10, 5.1f, 52, BALL + "grow .9 -2 44 12 56; push 11 55; scoop; wait .3; stack; wait .5; up 13 58");
        assertChime();
    }

    @Test
    void theChimeBehindTheDoorNeedsThePorcupine() {
        play(36, 10.6f, 15, "go 38.8 13.5; until door; go 44.5 14");
        assertChime();
    }

    @Test
    void theChimeOverTheLakeIsReachedFromTheBall() {
        player.place(new Vector3f(0, 7.1f, 6), 0);
        run.play(BALL + "grow 1.75 -16 1 16 11; push 4 -1.5; mount; ride 7.5 -16; jump 8 -21", 80);
        assertChime();
    }

    @Test
    void theSmallHoleBlowsHimToAChime() {
        play(-52, 8.1f, 38, "go -56.5 36.5; rise 12.5 -54 33; go -54 33");
        assertChime();
    }

    @Test
    void theChimeBesideTheTrailIsAJumpAway() {
        play(52, 20.5f, -33, "go 55 -33; jump 63 -34; go 63 -34");
        assertChime();
    }
}
