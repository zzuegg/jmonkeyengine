package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.CrabPuppet;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Collects what shines, and nothing shines like the top of a tower of shells. It sneaks up while Jaime is away, takes the
 * highest shell and runs home with it. It is a coward: it keeps its distance, and drops the shell when it is caught.
 */
final class MagpieCrab extends CleverCrab {

    private enum Plan { WAIT, SNEAK, GRAB, RUN, HIDE }

    private static final String OUTFIT = "Models/Cove/MagpieOutfit.gltf";
    private static final float SMELLS = 16;                    // how far away from its home a tower can be
    private static final float AFRAID = 5.5f;                  // of Jaime
    private static final float PATIENCE = 3;                   // how long he has to be away before it dares

    private Plan plan = Plan.WAIT;
    private float planTime;
    private float safe;
    private Shell loot;

    MagpieCrab(Session session, Level.Marker marker) {
        super(session, marker, .8f, OUTFIT, 5);
    }

    private void set(Plan next) {
        plan = next;
        planTime = 0;
    }

    @Override
    protected void think(Session session, float dt) {
        planTime += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        ShellTower tower = findTower(session);
        boolean guarded = tower != null && tower.getBase().distance(p) < AFRAID;
        safe = tower == null || tower.getCount() < 2 || guarded ? 0 : safe + dt;
        boolean close = distanceTo(p) < AFRAID * .6f && session.isPlaying();
        switch (plan) {
            case WAIT -> {
                mood = CrabPuppet.Mood.CALM;
                walkTo(home, 2);
                if (tower != null) {
                    lookAt(tower.getBase(), 3, dt);
                }
                if (safe > PATIENCE) {
                    session.getSounds().pitch(Sounds.Id.CRAB, walker.position, 1.5f);
                    set(Plan.SNEAK);
                } else if (close) {
                    set(Plan.HIDE);
                }
            }
            case SNEAK -> {
                if (tower == null || guarded || close || tower.getCount() < 2 || planTime > 15) {
                    set(Plan.HIDE);
                    return;
                }
                lookAt(tower.getBase(), 6, dt);
                Vector3f top = tower.getTop().getPosition();
                if (distanceTo(top) < 1.15f) {
                    loot = tower.getTop();
                    session.getSounds().pitch(Sounds.Id.CRAB, walker.position, 1.7f);
                    set(Plan.GRAB);
                } else {
                    walkTo(top, 2.6f);
                }
            }
            case GRAB -> {
                // the shell comes down in a small arc
                float t = Math.min(1, planTime / .35f);
                Vector3f to = overHead();
                Vector3f from = loot.getPosition();
                loot.carry(from.clone().interpolateLocal(to, t * t));
                if (t >= 1) {
                    set(Plan.RUN);
                }
            }
            case RUN -> {
                mood = CrabPuppet.Mood.RUSHING;
                loot.carry(overHead());
                lookAt(home, 9, dt);
                if (walkTo(home, 4.6f) || planTime > 10) {
                    letGo(session);
                    set(Plan.HIDE);
                }
            }
            case HIDE -> {
                // away from him, while he is near
                mood = CrabPuppet.Mood.ANGRY;
                lookAt(p, 8, dt);
                if (close) {
                    Vector3f away = walker.position.subtract(p).setY(0).normalizeLocal();
                    walkTo(walker.position.add(away.multLocal(2)), 4.2f);
                } else if (planTime > 3) {
                    set(Plan.WAIT);
                }
            }
        }
    }

    private Vector3f overHead() {
        return walker.position.add(0, .60f * size, 0);
    }

    private ShellTower findTower(Session session) {
        for (Entity e : session.getEntities()) {
            if (e instanceof ShellTower t && t.getBase().distance(home) < SMELLS) {
                return t;
            }
        }
        return null;
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (isBeaten()) {
            return false;
        }
        beat(session, push);
        return true;
    }

    @Override
    protected void struck(Session session, boolean stomped) {
        Vector3f away = walker.position.subtract(session.getPlayer().getPosition()).setY(0).normalizeLocal();
        beat(session, stomped ? new Vector3f(0, 5, 0) : away.multLocal(9).setY(8));
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (!isBeaten() && walker.position.distance(from) < radius) {
            letGo(session);
            set(Plan.HIDE);
        }
    }

    @Override
    protected void letGo(Session session) {
        if (loot != null) {
            loot.push(new Vector3f(FastMath.sin(look), 0, FastMath.cos(look)), 2);
            loot = null;
        }
    }

    @Override
    protected boolean isCarrying() {
        return loot != null;
    }
}
