package org.jmonkeyengine.games.jaime.worlds.frostcap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.HeadlessRun;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.junit.jupiter.api.Test;

/** Plays the grey test level: each idea of the snowball works, and only with a ball of the right size. */
class SnowballTest {

    private static final String BALL = "wait .5; scoop; drop; ";

    private final HeadlessRun run = new HeadlessRun("frost-test");
    private final PlayerBody player = run.getSession().getPlayer();
    private final FrostRules rules = (FrostRules) run.getSession().getRules();

    private void play(float x, float y, float z, String plan) {
        player.place(new Vector3f(x, y, z), 0);
        assertTrue(run.play(plan, 90), () -> "stuck at " + player.getPosition() + " after " + run.getSeconds() + " s");
    }

    private void assertLantern(String id) {
        assertTrue(run.getSession().getLanterns().contains(id), () -> "no lantern at " + player.getPosition());
    }

    @Test
    void aBigBallBreaksTheWallOfIce() {
        play(0, .1f, 6, BALL + "grow 1.15 -8 6 8 26; push 0 28; push 0 39; go -4 36.5; go -5 39");
        assertLantern("wall");
    }

    @Test
    void aSmallBallDoesNotBreakTheWall() {
        play(0, .1f, 29.5f, BALL);
        run.play("push 0 39", 12);
        assertFalse(rules.getIces().get(0).isRemoved());
    }

    @Test
    void twoPluggedHolesMakeTheThirdOneAnElevator() {
        play(0, .1f, 40, BALL + "grow .85 -7 41 7 49; push -6 52; wait 1; go 0 43; " + BALL
                + "grow .85 -7 40 7 47; push 6 52; wait 1; go 0 60; go 0 64.5; rise 7.6 0 70; go 5 71");
        assertLantern("steam");
    }

    @Test
    void withoutPlugsTheSteamIsTooWeak() {
        player.place(new Vector3f(0, .1f, 60), 0);
        assertFalse(run.play("go 0 64.5; rise 7.6 0 70", 14));
    }

    @Test
    void aBigBallIsABoat() {
        play(0, 7.1f, 80, BALL + "grow 1.75 -8 79 8 91; push 0 88; mount");
        run.play("ride 0 128", 16);
        play(player.getPosition().x, player.getPosition().y, player.getPosition().z, "off 0 131; go -5 128");
        assertLantern("lake");
        assertEquals(PlayerBody.MAX_HEALTH, player.getHealth());
    }

    @Test
    void aSmallBoatMeltsTooEarly() {
        play(0, 7.1f, 80, BALL + "grow 1.1 -8 79 8 91; push 0 90; mount");
        run.play("ride 0 128", 16);
        run.play("wait 3", 4);
        assertTrue(player.getHealth() < PlayerBody.MAX_HEALTH);
        assertTrue(player.getPosition().z < 98, "back on the bank, not at " + player.getPosition());
    }

    @Test
    void aBiggerBallSwallowsTheImpsAndMeltsThroughTheGate() {
        play(0, 7.1f, 126, BALL + "grow 1.0 -9 125.5 9 129.5; hunt imps; push 0 137; push 0 152; push -5 156; wait 1; "
                + "go 5 158.5; rise 13.6 5 162; go 0 163");
        assertLantern("gate");
    }

    @Test
    void aSnowMonkeyThrowsHimUp() {
        play(0, 13.1f, 170, BALL + "grow .95 -7 169 4 176; push -4 181; scoop; wait .3; stack; wait .5; up -4 187; go 0 187");
        assertLantern("friend");
    }

    @Test
    void thePorcupineMeltsTheDoor() {
        play(3, 13.1f, 177, "go 7.2 174; until door; go 4 169");
        assertLantern("door");
    }

    @Test
    void aThrownBallFreezesThePorcupine() {
        play(0, 13.1f, 172, "wait .5; scoop; go 2 177; throw Porcupine");
        assertTrue(rules.getPorcupines().get(0).isFrozen());
        assertNull(rules.getHeld());
        run.play("wait 10", 11);
        assertFalse(rules.getPorcupines().get(0).isFrozen());
    }

    /** Rolls the first imp into a ball that stands at a place. */
    private Snowball ballWithImp(float x, float y, float z) {
        Snowball ball = addBall(x, y, z, .8f);
        ball.rollUp(run.getSession(), rules.getImps().get(0));
        run.play("wait .1", 5);
        return ball;
    }

    private Snowball addBall(float x, float y, float z, float radius) {
        Snowball ball = rules.addBall(run.getSession(), new Vector3f(x, y, z), radius);
        run.getSession().add(ball);
        return ball;
    }

    @Test
    void anImpMovesIntoTheBallThatSwallowsItsOwn() {
        FrostImp imp = rules.getImps().get(0);
        Snowball small = ballWithImp(0, 1, 10);
        Snowball big = addBall(0, 1.7f, 12.2f, 1.6f);
        small.getVelocity().set(0, 0, 4);
        run.play("wait 1", 5);
        assertTrue(small.isRemoved());
        big.getVelocity().set(0, 0, 5);
        run.play("wait 1", 5);
        assertEquals(0, imp.getPlace().distance(big.getPosition()), .2f);
        assertFalse(imp.isFree());
    }

    @Test
    void aBeatenImpIsGone() {
        FrostImp imp = rules.getImps().get(0);
        ballWithImp(0, 1, 10).burst(run.getSession());         // it was counted, so it does not come back
        run.play("wait .1", 5);
        assertTrue(imp.isRemoved());
        assertFalse(rules.getImps().contains(imp));
    }

    @Test
    void anImpIsFreeWhenItsBallFallsOutOfTheWorld() {
        FrostImp imp = rules.getImps().get(0);
        Snowball ball = ballWithImp(0, 1, 10);
        ball.getPosition().y = run.getSession().getLevel().getKillHeight() - 1;
        run.play("wait .2", 5);
        assertTrue(ball.isRemoved());
        assertTrue(imp.isRemoved(), "it still sits in a ball that is gone");
    }

    @Test
    void snowComesBackSoThatHeIsNeverStuck() {
        play(0, .1f, 6, BALL + "grow 1.6 -8 6 8 26; wait 11; wait 11; wait 11; wait 10; go 0 16; scoop");
        assertEquals(Snowball.NEW, rules.getHeld().getRadius(), .01f);
    }
}
