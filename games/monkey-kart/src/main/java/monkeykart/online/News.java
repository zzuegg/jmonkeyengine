package monkeykart.online;

import com.jme3.math.Vector3f;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import monkeykart.race.ItemType;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;

/** Something that happened in the race of the host. */
final class News {
    /** The step of the race in which it happened. */
    final int tick;
    final RaceEvent event;

    private News(int tick, RaceEvent event) {
        this.tick = tick;
        this.event = event;
    }

    /** @param events by the tick of the network */
    static Message write(int race, int startTick, Map<Integer, List<RaceEvent>> events) {
        return new Message(Message.Kind.NEWS, out -> {
            out.writeInt(race);
            for (Map.Entry<Integer, List<RaceEvent>> entry : new TreeMap<>(events).entrySet()) {
                for (RaceEvent event : entry.getValue()) {
                    out.writeInt(entry.getKey() - startTick);
                    out.writeByte(event.type.ordinal());
                    out.writeByte(event.kart == null ? -1 : event.kart.index);
                    out.writeByte(event.item == null ? -1 : event.item.ordinal());
                    out.writeFloat(event.position.x);
                    out.writeFloat(event.position.y);
                    out.writeFloat(event.position.z);
                    out.writeFloat(event.value);
                    out.writeBoolean(event.isOfDriving);
                }
            }
        });
    }

    /** Ignores news of another race. */
    static void read(Message message, int number, Race race, Consumer<News> store) throws IOException {
        message.read(in -> {
            if (in.readInt() != number) {
                return;
            }
            while (in.available() > 0) {
                int tick = in.readInt();
                RaceEvent.Type type = RaceEvent.Type.values()[in.readByte()];
                int kartIndex = in.readByte();
                Kart kart = kartIndex < 0 ? null : race.karts().get(kartIndex);
                if (!fits(type, kart, race)) {
                    throw new IOException("Not in this race: " + type);
                }
                int itemIndex = in.readByte();
                ItemType item = itemIndex < 0 ? null : ItemType.values()[itemIndex];
                Vector3f position = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
                store.accept(new News(tick, new RaceEvent(type, kart, item, position, in.readFloat(),
                        in.readBoolean())));
            }
        });
    }

    /** @return whether something can happen in this kind of race, and has a kart if it needs one */
    private static boolean fits(RaceEvent.Type type, Kart kart, Race race) {
        switch (type) {
            case HEIST_APPEARED:
                return race.heist() != null;
            case HEIST_TAKEN:
            case HEIST_STOLEN:
            case HEIST_THROWN:
            case HEIST_DROPPED:
            case HEIST_DELIVERED:
                return race.heist() != null && kart != null;
            case CARDS_DEALT:
            case CARD_PLAYED:
                return race.meddler() != null && kart != null;
            default:
                return true;
        }
    }
}
