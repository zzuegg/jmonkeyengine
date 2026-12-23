package org.jmonkeyengine.games.jaime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Playground;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Plays the playground without graphics and checks that the moves reach what the level design relies on. */
class PlayerBodyTest {

    private static final float DT = 1 / 60f;
    private Level level;
    private PlayerBody body;
    private final InputFrame in = new InputFrame();
    private final Set<Move> seen = EnumSet.noneOf(Move.class);
    private float highest;

    @BeforeEach
    void setUp() {
        level = new Level(Playground.build(null));
        body = new PlayerBody(level.getWorld(), level.getVines(), (e, s) -> { });
        body.setSeaLevel(level.getSeaLevel());
        at(0, 0, 0, 0);
    }

    private void at(float x, float y, float z, float yaw) {
        body.place(new Vector3f(x, y, z), yaw);
        run(20);
        seen.clear();
        highest = body.getPosition().y;
    }

    private void step() {
        level.step(DT);
        body.step(in, 0, DT);
        in.jump = in.attack = in.crouch = in.interact = in.ability = false;
        seen.add(body.getMove());
        highest = Math.max(highest, body.getPosition().y);
        Vector3f p = body.getPosition();
        assertTrue(Float.isFinite(p.x + p.y + p.z));
    }

    private void run(int steps) {
        for (int i = 0; i < steps; i++) {
            step();
        }
    }

    private boolean runUntil(int limit, BooleanSupplier done) {
        for (int i = 0; i < limit && !done.getAsBoolean(); i++) {
            step();
        }
        return done.getAsBoolean();
    }

    private String state() {
        return body.getMove() + " at " + body.getPosition() + " moving " + body.getVelocity() + " after " + seen;
    }

    private void press() {
        in.jump = true;
        in.jumpHeld = true;
    }

    private void stick(float x, float z) {
        in.moveX = -x;                     // the camera looks along +Z, so its right is -X
        in.moveY = z;
    }

    @Test
    void standsStill() {
        run(60);
        assertTrue(body.isGrounded());
        assertEquals(0, body.getPosition().y, 1e-3f);
        assertEquals(0, body.horizontalSpeed(), 1e-3f);
    }

    @Test
    void runsAtFullSpeedAndStops() {
        at(-25, 0, 0, 0);
        stick(1, 0);
        run(60);
        assertEquals(PlayerBody.RUN_SPEED, body.horizontalSpeed(), .05f);
        assertTrue(body.getPosition().x > -19);
        stick(0, 0);
        run(30);
        assertEquals(0, body.horizontalSpeed(), .01f);
    }

    @Test
    void jumpHeights() {
        press();
        runUntil(120, () -> body.isGrounded() && seen.contains(Move.JUMP));
        assertEquals(2.2f, highest, .12f);
        at(0, 0, 0, 0);
        in.jump = true;                    // a tap
        in.jumpHeld = false;
        runUntil(120, () -> body.isGrounded() && seen.contains(Move.JUMP));
        assertTrue(highest < 1.2f, "tap jumped " + highest);
        at(0, 0, 0, 0);
        in.crouchHeld = true;
        run(5);
        press();
        runUntil(120, () -> body.isGrounded() && seen.contains(Move.BACKFLIP));
        assertEquals(4.2f, highest, .15f);
    }

    @Test
    void tripleJumpNeedsThreeJumps() {
        at(-25, 0, -30, 0);
        stick(1, 0);
        run(30);
        for (Move m : new Move[] {Move.JUMP, Move.DOUBLE_JUMP, Move.TRIPLE_JUMP}) {
            highest = 0;
            press();
            run(3);
            assertEquals(m, body.getMove());
            assertTrue(runUntil(120, body::isGrounded), this::state);
        }
        assertEquals(4.5f, highest, .15f);
    }

    @Test
    void longJumpCoversNineMetres() {
        at(-25, 0, -30, 0);
        stick(1, 0);
        run(40);
        in.crouch = in.crouchHeld = true;
        step();
        press();
        step();
        assertEquals(Move.LONG_JUMP, body.getMove());
        float from = body.getPosition().x;
        assertTrue(runUntil(120, body::isGrounded), this::state);
        assertEquals(9.3f, body.getPosition().x - from, .8f);
    }

    @Test
    void walksUpStairsAndRamps() {
        at(-10, 0, 5, 0);
        stick(0, 1);
        runUntil(120, () -> body.getPosition().z > 12);
        assertEquals(1.1f, body.getPosition().y, .05f);
        assertFalse(seen.contains(Move.FALL));
        at(0, 0, 9, 0);
        stick(0, 1);
        assertTrue(runUntil(120, () -> body.getPosition().z > 18), this::state);
        assertTrue(body.getPosition().y > 1.8f, "ramp height " + body.getPosition().y);
        assertFalse(seen.contains(Move.FALL));
    }

    @Test
    void cannotWalkUpASixtyDegreeSlope() {
        at(6, 0, 12, 0);
        stick(0, 1);
        run(120);
        assertTrue(body.getPosition().y < .5f, "height " + body.getPosition().y);
    }

    @Test
    void neverPassesThroughWalls() {
        for (int angle = 0; angle < 360; angle += 15) {
            float x = FastMath.sin(angle * FastMath.DEG_TO_RAD);
            float z = FastMath.cos(angle * FastMath.DEG_TO_RAD);
            at(10 - x * 6, 0, 8 - z * 6, 0);
            stick(x, z);
            for (int i = 0; i < 90; i++) {
                if (i % 30 == 10) {
                    in.attack = true;
                }
                step();
                Vector3f p = body.getPosition();
                boolean inside = Math.abs(p.x - 10) < 1.95f && Math.abs(p.z - 8) < 1.95f && p.y < 1.9f;
                assertFalse(inside, "inside the block at " + p + ", angle " + angle);
                assertTrue(p.y > -.05f, "fell through the ground at " + p);
            }
        }
    }

    @Test
    void wallJumpsUpBetweenTwoWalls() {
        at(-14.25f, 0, -10, -FastMath.HALF_PI);
        stick(-1, 0);
        press();
        int side = -1;
        for (int jumps = 0; jumps < 6 && body.getPosition().y < 8; jumps++) {
            assertTrue(runUntil(90, () -> body.getMove() == Move.WALL_SLIDE || body.getPosition().y > 8), "no slide after jump " + jumps);
            if (body.getPosition().y > 8) {
                break;
            }
            press();
            step();
            assertEquals(Move.WALL_JUMP, body.getMove());
            side = -side;
            stick(side, 0);
            run(8);
        }
        assertTrue(highest > 6.5f, "reached " + highest);
    }

    @Test
    void climbsTheVineAndJumpsToTheLedge() {
        at(-4, 0, -9.5f, FastMath.PI);
        stick(0, -1);
        run(5);
        press();
        assertTrue(runUntil(90, () -> body.getMove() == Move.CLIMB), this::state);
        // on the vine, up on the stick climbs
        stick(0, 1);
        run(130);
        assertTrue(body.getPosition().y > 6, "climbed to " + body.getPosition().y);
        stick(0, -1);
        press();
        step();
        assertTrue(runUntil(120, body::isGrounded), this::state);
        assertEquals(7, body.getPosition().y, .05f);
    }

    @Test
    void ridesTheMovingPlatform() {
        Vector3f p = level.getPlatforms().get(0).getPosition();
        at(p.x, p.y + 1, p.z, 0);
        assertTrue(runUntil(60, body::isGrounded), this::state);
        for (int i = 0; i < 600; i++) {
            step();
            assertTrue(body.isGrounded(), "fell off in step " + i);
            assertEquals(p.y + .2f, body.getPosition().y, .06f);
            assertEquals(p.z, body.getPosition().z, .3f);
        }
    }

    @Test
    void swimsAndJumpsOut() {
        at(45, 1, 0, 0);
        assertTrue(runUntil(200, () -> body.getMove() == Move.SWIM), this::state);
        run(120);
        assertEquals(-2.72f, body.getPosition().y, .1f);
        stick(-1, 0);
        run(30);
        press();
        step();
        assertEquals(Move.JUMP, body.getMove());
    }

    @Test
    void poundsAndTakesDamage() {
        press();
        run(12);
        in.crouch = in.crouchHeld = true;
        assertTrue(runUntil(90, () -> body.getMove() == Move.POUND_LAND), this::state);
        in.crouchHeld = false;
        run(60);
        assertTrue(body.hurt(new Vector3f(1, 0, 0)));
        assertFalse(body.hurt(new Vector3f(1, 0, 0)), "protected for a moment");
        assertEquals(PlayerBody.MAX_HEALTH - 1, body.getHealth());
        run(120);
        assertEquals(Move.GROUND, body.getMove());
        assertTrue(body.getPosition().x < -1);
    }

    @Test
    void nothingWakesHimWhenHisHealthIsGone() {
        at(0, 0, 0, 0);
        for (int i = 0; i < 4; i++) {
            body.hurt(new Vector3f(1, 0, 0));
            run(180);
        }
        assertEquals(0, body.getHealth());
        body.bounce(true);
        run(60);
        assertEquals(Move.SLEEP, body.getMove());
    }

    @Test
    void fliesByTradingHeightForSpeed() {
        body.learn(Ability.LANTERN_WINGS);
        at(-30, 0, -30, 0);
        body.launch(17);
        assertTrue(runUntil(90, () -> body.getMove() == Move.WINGS), state());
        run(30);
        float start = body.getPosition().y;
        run(120);
        float glided = start - body.getPosition().y;
        assertTrue(glided > .3f && glided < 5, "sinks " + glided + " m in two seconds");
        // dives, and gets part of the height back
        body.place(new Vector3f(-30, 60, -30), 0);
        body.launch(12);
        assertTrue(runUntil(90, () -> body.getMove() == Move.WINGS), state());
        in.moveY = 1;
        run(100);
        float fast = body.getVelocity().length();
        in.moveY = -1;
        assertTrue(runUntil(90, () -> body.getVelocity().y > 0), state());
        float low = body.getPosition().y;
        float top = 60 - low;
        highest = low;
        run(180);
        float climbed = highest - low;
        assertTrue(climbed > top * .35f && climbed < top * .9f, "climbs " + climbed + " after falling " + top);
    }

    @Test
    void flightEndsWithTheGlow() {
        body.learn(Ability.LANTERN_WINGS);
        body.place(new Vector3f(0, 500, 0), 0);
        body.launch(12);
        assertTrue(runUntil(90, () -> body.getMove() == Move.WINGS), state());
        for (int i = 0; i < 40; i++) {
            in.jump = true;
            run(20);
        }
        assertTrue(body.getGlow() < .11f, "glow " + body.getGlow());
        assertTrue(runUntil(900, () -> body.getMove() == Move.FALL), state());
    }

    @Test
    void drumsOnlyWithEnoughGlow() {
        body.learn(Ability.CHEST_DRUM);
        int drums = 0;
        for (int i = 0; i < 6; i++) {
            in.ability = true;
            step();
            drums += body.getMove() == Move.DRUM ? 1 : 0;
            run(54);
        }
        assertTrue(drums >= 4, "drums " + drums);
        assertEquals(Move.GROUND, body.getMove());
    }

    @Test
    void swingsFromHookToHook() {
        body.learn(Ability.TAIL_HOOK);
        body.setHooks(level.getHooks());
        at(-26, 0, -4, 0);
        for (int i = 0; i < 4; i++) {
            in.moveY = 1;
            assertTrue(runUntil(120, () -> {
                in.ability = body.findHook() != null;
                return body.getMove() == Move.HOOKED;
            }), "hook " + i + " " + state());
            in.ability = false;
            float z = body.getHook().position.z;
            assertEquals(2 + i * 8, z, .01f, "caught hook " + i);
            assertTrue(runUntil(240, () -> body.getMoveTime() > .4f && body.getVelocity().y > 2.5f && body.getVelocity().z > 3), state());
            assertTrue(body.getPosition().y > .3f, state());
            in.jump = true;
            step();
        }
    }

    @Test
    void acornCopterFitsThroughGapsAndHovers() {
        body.learn(Ability.ACORN_COPTER);
        at(-34, 0, -13, 0);
        in.moveY = 1;
        run(90);
        assertTrue(body.getPosition().z < -9.9f, "too big for the gap: " + state());
        in.ability = true;
        step();
        assertTrue(body.getSize() < .5f);
        run(45);
        assertTrue(body.getPosition().z > -9.5f, "small enough: " + state());
        in.ability = true;
        step();
        assertTrue(body.getSize() < .5f, "no room to grow here");
        assertTrue(runUntil(120, () -> body.getPosition().z > -5), state());
        in.jump = in.jumpHeld = true;
        assertTrue(runUntil(90, () -> body.getMove() == Move.COPTER), state());
        run(150);
        assertEquals(Move.COPTER, body.getMove(), "still up after 2.5 seconds");
        in.jumpHeld = false;
        assertTrue(runUntil(200, body::isGrounded), state());
        in.ability = true;
        step();
        assertEquals(1, body.getSize());
    }

    private void makeTiny() {
        body.learn(Ability.ACORN_COPTER);
        body.setSmallSize(.2f);
        in.ability = true;
        step();
        in.clear();
        assertEquals(.2f, body.getSize(), state());
    }

    @Test
    void theWorldGrowsAroundHimWhenHeIsTiny() {
        at(-20, 0, 0, 0);
        makeTiny();
        press();
        assertTrue(runUntil(60, () -> !body.isGrounded()), state());
        in.jumpHeld = true;
        runUntil(20, () -> body.getVelocity().y <= 0);
        assertEquals(2.2f * .2f, highest, .06f, "a fifth of his usual jump");
        in.clear();
        runUntil(120, body::isGrounded);
        float x = body.getPosition().x;
        stick(-1, 0);
        run(60);
        float way = Math.abs(body.getPosition().x - x);
        assertTrue(way > 1.6f && way < 2.4f, "ran " + way);
        assertEquals(PlayerBody.RUN_SPEED, body.toOwnSpeed(body.horizontalSpeed()), .1f, state());
        in.clear();
        in.ability = true;
        step();
        assertEquals(1, body.getSize());
        assertTrue(body.horizontalSpeed() > 6, "keeps running: " + state());
    }

    @Test
    void tinyJaimeNeverGoesThroughThinThings() {
        // a floor and a wall of a single layer of triangles, hit at every angle and as fast as possible
        CollisionMesh sheet = new CollisionMesh(new float[] {
            -5, 20, -5, -5, 20, 5, 5, 20, 5, -5, 20, -5, 5, 20, 5, 5, 20, -5,
            -5, 20, 2, 5, 25, 2, 5, 20, 2, -5, 20, 2, -5, 25, 2, 5, 25, 2});
        level.getWorld().add(sheet);
        for (int i = 0; i < 24; i++) {
            at(-2, 20, 1, 0);
            makeTiny();
            float a = i * FastMath.TWO_PI / 24;
            body.throwAt(new Vector3f(FastMath.sin(a) * 9, i % 3 * 3, Math.abs(FastMath.cos(a)) * 9));
            for (int k = 0; k < 90; k++) {
                stick(0, 1);
                in.crouch = k == 40;
                step();
                if (Math.abs(body.getPosition().x) > 4.9f) {
                    break;                                     // past the end of both
                }
                assertTrue(body.getPosition().z < 2 && body.getPosition().y > 19.99f, "throw " + i + ": " + state());
            }
            in.clear();
        }
    }

    @Test
    void growingNeedsRoomAndNeverGoesThroughWalls() {
        CollisionMesh room = new CollisionMesh(new float[] {
            -5, 20, -5, -5, 20, 5, 5, 20, 5, -5, 20, -5, 5, 20, 5, 5, 20, -5,
            -5, 20, 2, 5, 25, 2, 5, 20, 2, -5, 20, 2, -5, 25, 2, 5, 25, 2,
            0, 20.9f, -5, 5, 20.9f, 5, 0, 20.9f, 5, 0, 20.9f, -5, 5, 20.9f, -5, 5, 20.9f, 5});
        level.getWorld().add(room);
        at(-2, 20, 1, 0);
        makeTiny();
        stick(0, 1);
        run(60);
        in.clear();
        assertTrue(body.getPosition().z > 1.9f, "right at the wall: " + state());
        in.ability = true;
        step();
        assertEquals(1, body.getSize(), "steps away from the wall to have room");
        assertTrue(body.getPosition().z < 1.8f, state());
        at(2, 20, 0, 0);
        makeTiny();
        in.ability = true;
        step();
        assertEquals(.2f, body.getSize(), "too low");
    }

    @Test
    void someWorldsKeepHimBig() {
        at(-20, 0, 0, 0);
        body.learn(Ability.ACORN_COPTER);
        body.setSmallSize(1);
        in.ability = true;
        step();
        assertEquals(1, body.getSize());
    }

    @Test
    void noseBalloonRisesAndShootsHimBackwards() {
        body.learn(Ability.NOSE_BALLOON);
        at(-20, 0, 0, 0);
        in.ability = in.abilityHeld = true;
        run(120);
        assertEquals(Move.BALLOON, body.getMove());
        assertTrue(body.getPosition().y > 3.5f, state());
        in.abilityHeld = false;
        step();
        assertEquals(Move.JET, body.getMove());
        assertTrue(runUntil(200, body::isGrounded), state());
        assertTrue(body.getPosition().z < -6, "shot away from where his nose pointed: " + state());
    }

    @Test
    void stripeRushRunsAlongWallsAndOverWater() {
        body.learn(Ability.STRIPE_RUSH);
        at(-36, 0, -8, 0);
        in.moveY = 1;
        in.ability = in.abilityHeld = true;
        run(12);
        assertEquals(Move.RUSH, body.getMove());
        in.moveX = .55f;                                       // towards -X, into the wall at an angle
        assertTrue(runUntil(60, () -> body.getRushWall() != null), state());
        in.moveX = 0;
        run(20);
        assertTrue(body.getRushWall() != null && body.getPosition().y > .8f, state());
        in.jump = true;
        step();
        assertEquals(Move.WALL_JUMP, body.getMove());
        assertTrue(body.getVelocity().x > 5 && body.getVelocity().z > 5, state());

        body.setSeaLevel(4);                                   // the playground under water
        at(-20, 4.5f, -20, 0);
        body.addGlow(1);
        in.clear();
        in.moveY = 1;
        in.ability = in.abilityHeld = true;
        run(80);
        assertEquals(4, body.getPosition().y, .1f, state());
        assertTrue(body.getPosition().z > -7, state());
        assertTrue(runUntil(200, () -> body.getMove() == Move.SWIM), "sinks when the glow is used up: " + state());
    }

    @Test
    void windCarriesTheBalloonHigherThanHim() {
        body.learn(Ability.NOSE_BALLOON);
        at(-20, 0, 0, 0);
        float plain = hoverHeight();
        at(-20, 0, 0, 0);
        in.ability = in.abilityHeld = true;
        float balloon = hoverHeight();
        assertTrue(plain > 3 && plain < 7.3f, "plain " + plain);
        assertTrue(balloon > plain + .7f, "balloon " + balloon + ", plain " + plain);
    }

    private float hoverHeight() {
        for (int i = 0; i < 180; i++) {
            float y = body.getPosition().y;
            if (y < 8) {
                body.blow(Vector3f.UNIT_Y, 15 * FastMath.sqrt(1 - y / 8));
            }
            step();
        }
        return body.getPosition().y;
    }

    @Test
    void hoveringCannotBeRepeatedToClimb() {
        body.learn(Ability.ACORN_COPTER);
        at(-20, 0, 0, 0);
        in.ability = true;
        step();
        in.jump = in.jumpHeld = true;
        for (int i = 0; i < 300; i++) {
            in.jumpHeld = i % 30 != 29;
            step();
        }
        assertTrue(highest < 3.2f, "highest " + highest);
    }

    @Test
    void aHitEndsTheRush() {
        body.learn(Ability.STRIPE_RUSH);
        at(-20, 0, -20, 0);
        in.moveY = 1;
        in.ability = in.abilityHeld = true;
        run(20);
        assertEquals(Move.RUSH, body.getMove());
        body.hurt(body.getPosition().add(0, 0, 1));
        seen.clear();
        run(60);
        assertFalse(seen.contains(Move.RUSH), state());
    }

    @Test
    void balloonStartsUnderWater() {
        body.learn(Ability.NOSE_BALLOON);
        body.setSeaLevel(4);
        at(-20, 3, 0, 0);
        body.getPosition().y = 2.4f;
        in.ability = in.abilityHeld = true;
        run(60);
        assertEquals(Move.BALLOON, body.getMove());
        assertTrue(body.getPosition().y > 4.5f, state());
    }
}
