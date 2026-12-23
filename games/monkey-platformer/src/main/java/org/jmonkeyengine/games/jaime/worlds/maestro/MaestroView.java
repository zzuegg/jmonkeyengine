package org.jmonkeyengine.games.jaime.worlds.maestro;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Puppet;

/** What the duel looks like: the maestro, his notes on the stage, and the lanterns of the arch. */
final class MaestroView {

    /** So many beats before an answer its ring starts to close. */
    private static final float RING_BEATS = 2;
    private static final float ARCH_RADIUS = 4.4f;
    /** He is a giant, but not that much of one. */
    private static final float SIZE = 1.3f;
    private static final ColorRGBA DARK = new ColorRGBA(.10f, .09f, .13f, 1);
    private static final ColorRGBA WARM = new ColorRGBA(3.4f, 2.1f, .8f, 1);
    private static final ColorRGBA GRAY = new ColorRGBA(.35f, .33f, .38f, .6f);

    private final Maestro maestro;
    private final Puppet puppet;
    private final Node world = new Node("Duel");
    private final Pad[] pads = new Pad[4];
    private final Material[] lamps = new Material[Maestro.LAMPS];
    private final float[] bright = new float[Maestro.LAMPS];
    private int bar = -1;
    private Maestro.Act shown;

    /** The place of one note: a disc with its symbol, a ring that closes on the beat, and the symbol once more in the air. */
    private static final class Pad {
        final Node node = new Node("Note");
        final Node turned = new Node("Symbol");
        final Geometry disc;
        final Geometry ring;
        final Geometry symbol;
        final Geometry[] all;
        float answered;

        Pad(AssetManager assets) {
            disc = flat(assets, "Effects/Duel/jump.png");
            ring = flat(assets, "Effects/Duel/ring.png");
            symbol = quad(assets, "Effects/Duel/jump.png");
            turned.attachChild(symbol);
            node.attachChild(disc);
            node.attachChild(ring);
            node.attachChild(turned);
            all = new Geometry[] {disc, ring, symbol};
        }

        private static Geometry flat(AssetManager assets, String texture) {
            Geometry g = quad(assets, texture);
            g.setLocalRotation(new Quaternion().fromAngleAxis(-FastMath.HALF_PI, Vector3f.UNIT_X));
            return g;
        }

        private static Geometry quad(AssetManager assets, String texture) {
            Quad shape = new Quad(2, 2);
            Geometry g = new Geometry("Mark", shape);
            shape.setBuffer(com.jme3.scene.VertexBuffer.Type.Position, 3, new float[] {-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0});
            shape.updateBound();
            Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            m.setTexture("ColorMap", assets.loadTexture(texture));
            m.setColor("Color", new ColorRGBA(1, 1, 1, 1));
            m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            m.getAdditionalRenderState().setDepthWrite(false);
            g.setMaterial(m);
            g.setQueueBucket(Bucket.Translucent);
            g.setShadowMode(ShadowMode.Off);
            return g;
        }
    }

    MaestroView(Session session, Maestro maestro, Node node) {
        this.maestro = maestro;
        AssetManager assets = session.getAssets();
        puppet = new Puppet(assets, session.getCamera(), "MaestroHowl");
        puppet.getModel().setLocalScale(SIZE);
        node.attachChild(puppet.getModel());
        for (int i = 0; i < pads.length; i++) {
            pads[i] = new Pad(assets);
            world.attachChild(pads[i].node);
        }
        // the arch stands behind his desk
        Node arch = new Node("Arch");
        arch.setLocalTranslation(maestro.getHome());
        arch.setLocalRotation(new Quaternion().fromAngleAxis(maestro.getHomeYaw(), Vector3f.UNIT_Y));
        for (int i = 0; i < lamps.length; i++) {
            float a = FastMath.PI * (i + .5f) / lamps.length;
            Geometry g = new Geometry("Lamp", new Sphere(12, 16, .34f));
            lamps[i] = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            lamps[i].setColor("Color", DARK.clone());
            g.setMaterial(lamps[i]);
            g.setLocalTranslation(FastMath.cos(a) * -ARCH_RADIUS, .4f + FastMath.sin(a) * ARCH_RADIUS, -1.6f);
            arch.attachChild(g);
        }
        world.attachChild(arch);
        session.getScene().attachChild(world);
    }

    /** @param step the time in simulation steps, with fractions */
    void show(Session session, float yaw, float step, float tpf) {
        puppet.getModel().setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));
        pose();
        showNotes(session, step, tpf);
        for (int i = 0; i < lamps.length; i++) {
            float goal = i < maestro.getLamps() ? 1 : 0;
            bright[i] += (goal - bright[i]) * Math.min(1, tpf * 7);
            // they breathe with the beat
            float swell = 1 + .25f * (float) Math.exp(-4 * (step / Metronome.BEAT % 1));
            ColorRGBA c = new ColorRGBA().interpolateLocal(DARK, WARM, bright[i]);
            lamps[i].setColor("Color", c.multLocal(1 + (swell - 1) * bright[i]));
        }
    }

    private void pose() {
        Maestro.Act act = maestro.getAct();
        boolean fresh = act != shown;
        shown = act;
        int beat = maestro.getMetronome().getStep() / Metronome.BEAT;
        switch (act) {
            case WAIT -> puppet.play("Idle", .3f);
            case BOW -> {
                if (fresh) {
                    puppet.play("Bow", .2f);
                } else if (puppet.isFinished()) {
                    puppet.play("Idle", .2f);
                }
            }
            case CALL, ANSWER, NOD -> {
                // his clips are one bar long, so each bar starts them anew and he never drifts from the music
                String clip = act == Maestro.Act.CALL ? "Phrase" : "Idle";
                if (!puppet.isPlaying(clip) || beat / 4 != bar) {
                    bar = beat / 4;
                    if (beat % 4 == 0) {
                        puppet.replay(clip, .12f);
                    } else {
                        puppet.play(clip, .2f);
                    }
                }
            }
            case INHALE -> puppet.play("Inhale", .1f);
            case HOWL -> puppet.play("Howl", .05f);
            case RAGE -> {
                if (fresh) {
                    puppet.replay("Stomp", .1f);
                }
            }
            case LEAP, RETURN -> {
                if (maestro.getSince() != bar) {
                    bar = maestro.getSince();
                    puppet.replay("Jump", .08f);
                }
            }
            case OFF_BEAT -> {
                if (fresh) {
                    puppet.replay("OffBeat", .1f);
                } else if (puppet.isFinished()) {
                    puppet.play("Dizzy", .2f);
                }
            }
            case HURT -> puppet.play("Hurt", .05f);
            case BEATEN -> puppet.play("Beaten", .1f);
        }
    }

    private void showNotes(Session session, float step, float tpf) {
        List<Note> notes = maestro.getNotes();
        for (int i = 0; i < pads.length; i++) {
            Pad pad = pads[i];
            if (i >= notes.size()) {
                pad.node.setCullHint(CullHint.Always);
                pad.answered = 0;
                continue;
            }
            Note note = notes.get(i);
            float sung = note.due - Maestro.PHRASE * Metronome.BEAT;
            float beats = (note.due - step) / Metronome.BEAT;    // until the answer
            boolean there = step > sung - Metronome.BEAT;
            pad.answered = note.result == Note.Result.OPEN ? 0 : pad.answered + tpf;
            pad.node.setCullHint(there && pad.answered < .6f ? CullHint.Inherit : CullHint.Always);
            if (!there) {
                continue;
            }
            // it flies from his baton for one beat, and lands on its own beat
            float fall = FastMath.clamp((step - sung) / Metronome.BEAT + 1, 0, 1);
            Vector3f start = maestro.getPosition().add(0, 2.6f, 0);
            Vector3f at = new Vector3f().interpolateLocal(start, note.place, fall);
            at.y += 4 * 2.5f * fall * (1 - fall) + .07f + .01f * i;
            pad.node.setLocalTranslation(at);
            for (Geometry g : new Geometry[] {pad.disc, pad.symbol}) {
                g.getMaterial().setTexture("ColorMap", session.getAssets().loadTexture("Effects/Duel/" + note.kind.name().toLowerCase(java.util.Locale.ROOT) + ".png"));
            }
            float gone = Math.min(1, pad.answered / .6f);
            boolean right = note.result != Note.Result.WRONG;
            boolean first = notes.stream().filter(n -> n.result == Note.Result.OPEN).findFirst().orElse(null) == note;
            float grow = right ? 1 + gone * 1.2f : 1 - gone * .5f;
            pad.disc.setLocalScale(1.15f * grow * (.35f + .65f * fall));
            color(pad.disc, right ? note.kind.color : GRAY, (1 - gone) * (first || fall < 1 ? 1 : .6f));
            // the ring touches the disc when the answer is due
            float open = FastMath.clamp(beats / RING_BEATS, 0, 1);
            pad.ring.setCullHint(beats < RING_BEATS && note.result == Note.Result.OPEN ? CullHint.Inherit : CullHint.Always);
            pad.ring.setLocalScale(1.15f + 2.3f * open);
            color(pad.ring, note.kind.color, 1 - .7f * open);
            // the symbol in the air faces the camera and pops on the beat
            float bob = .08f * FastMath.sin(step * .1f + i);
            pad.turned.setLocalTranslation(0, fall < 1 ? .2f : 2.35f + bob + gone * .8f, 0);
            float away = session.getPlayer().getPosition().distance(note.place);
            pad.turned.setLocalRotation(session.getCamera().getRotation());
            pad.symbol.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));
            pad.symbol.setLocalScale(.55f * (1 + .25f * Math.max(0, 1 - Math.abs(beats) * 3)));
            color(pad.symbol, right ? note.kind.color : GRAY, fall < 1 ? 0 : (1 - gone) * (first ? 1 : .7f) * FastMath.clamp(away - .6f, .25f, 1));
        }
    }

    private static void color(Geometry g, ColorRGBA color, float alpha) {
        g.getMaterial().setColor("Color", new ColorRGBA(color.r, color.g, color.b, color.a * alpha));
    }
}
