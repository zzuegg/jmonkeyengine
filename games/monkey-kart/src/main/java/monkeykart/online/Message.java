package monkeykart.online;

import com.jme3.network.AbstractMessage;
import com.jme3.network.serializing.Serializable;
import com.jme3.network.serializing.Serializer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** What host and guests tell each other besides where everything is. Always arrives, and in order. */
@Serializable
public final class Message extends AbstractMessage {

    /** What a message is about. */
    enum Kind {
        /** From a guest: the name and the driver of its player. */
        HELLO,
        /** From the host: who is there, and what they are going to race. */
        LOBBY,
        /** From the host: a race to load. */
        START,
        /** From a guest: it has loaded the race. */
        READY,
        /** From the host: what happened in the race. */
        NEWS,
        /** From the host: everybody goes back to the lobby. */
        END
    }

    /** Writes the content of a message. */
    interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    /** Reads the content of a message. */
    interface Reader {
        void read(DataInputStream in) throws IOException;
    }

    private byte kind;
    private byte[] content;

    /** For the network. */
    public Message() {
        super(true);
    }

    Message(Kind kind, Writer writer) {
        super(true);
        this.kind = (byte) kind.ordinal();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            writer.write(new DataOutputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        content = bytes.toByteArray();
    }

    /**
     * Makes the network know this class. Both sides need it before they start.
     *
     * @param isHost true for a host, who needs a new registry, because the host before closed it
     */
    static synchronized void register(boolean isHost) {
        if (isHost || Serializer.getExactSerializerRegistration(Message.class) == null) {
            Serializer.initialize();
            Serializer.registerClass(Message.class);
        }
    }

    /** @return the number of bytes in it */
    int size() {
        return content == null ? 0 : content.length;
    }

    /** @return what it is about, or null if this version of the game does not know it */
    Kind kind() {
        return kind < 0 || kind >= Kind.values().length ? null : Kind.values()[kind];
    }

    /** @throws IOException if the content is not what the reader expects */
    void read(Reader reader) throws IOException {
        reader.read(new DataInputStream(new ByteArrayInputStream(content == null ? new byte[0] : content)));
    }
}
