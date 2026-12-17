package emu.grasscutter.game.inventory;

import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.WriteConcern;
import com.mongodb.client.*;
import dev.morphia.Datastore;
import dev.morphia.Morphia;
import dev.morphia.mapping.Mapper;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.UUID;
import org.bson.Document;

/**
 * Keep item writes on the real guarded Mongo path. A Datastore.save stub cannot observe an item
 * insert/replace. Business tests can interrupt synchronous checkpoints without counting setup
 * writes from the background inventory queue.
 */
public final class ItemFlowTestStore implements AutoCloseable {
    private final MongoClient client;
    private final Datastore store;
    private final Datastore observed;

    public ItemFlowTestStore(Runnable beforeWrite) {
        String uri = System.getenv("LUNAGC_TEST_MONGO_URI");
        if (uri == null || uri.isBlank()) throw new IllegalStateException("Isolated Mongo URI required");
        client = MongoClients.create(uri);
        store = Morphia.createDatastore(client, "lunagc_item_flow_" + UUID.randomUUID().toString().replace("-", ""));
        try {
            observed = observe(store, beforeWrite);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    public Datastore datastore() {
        return observed;
    }

    public static Datastore observe(Datastore store, Runnable beforeWrite) {
        if (!store.getDatabase().getName().startsWith("lunagc_"))
            throw new IllegalArgumentException("Expected an isolated test database");
        var thread = Thread.currentThread();
        var mapper = store.getMapper();
        mapper.map(GameItem.class, emu.grasscutter.game.player.Player.class);
        var collection = new ItemSaveGuard.MongoStorage(store).collection;
        assertEquals(WriteConcern.MAJORITY.withJournal(true), collection.getWriteConcern());
        var observer = new Mapper(store, mapper.getCodecRegistry(), mapper.getOptions()) {
            @Override
            public <T> MongoCollection<T> getCollection(Class<T> type) {
                return mapper.getCollection(type);
            }

            @Override
            public Document toDocument(Object item) {
                if (item instanceof GameItem && Thread.currentThread() == thread) beforeWrite.run();
                return mapper.toDocument(item);
            }
        };
        return (Datastore) Proxy.newProxyInstance(
                Datastore.class.getClassLoader(),
                new Class<?>[] {Datastore.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getMapper")) return observer;
                    if ((method.getName().equals("save") || method.getName().equals("delete"))
                            && args.length == 2) beforeWrite.run();
                    try {
                        return method.invoke(store, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }

    @Override
    public void close() {
        try {
            store.getDatabase().drop();
        } finally {
            client.close();
        }
    }
}
