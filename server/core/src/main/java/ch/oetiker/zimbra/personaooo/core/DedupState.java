package ch.oetiker.zimbra.personaooo.core;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Per-persona record of the senders that already received an auto-reply.
 *
 * <p>JSON shape: {@code {"<identityId>": {"rev": 3, "sent": {"<sender>": <epochMillis>}}}}.
 * A changed {@code rev} discards the persona's state.
 *
 * <p>Mutable and not thread-safe; intended for one delivery
 * (parse, sentAt, record, toJson).
 */
public final class DedupState {

    /**
     * Most senders kept over all personas. The state is one metadata value per mailbox,
     * rewritten on every reply; a busy address such as info@ would otherwise grow it without
     * bound within the cache period. When full, the oldest entries go: those senders may get
     * a second persona reply before the cache period ends, while Zimbra's own reply stays
     * silent through its own table. About 45 bytes per entry.
     */
    public static final int MAX_SENDERS = 5000;

    private static final class PersonaState {
        long rev;
        final Map<String, Long> sent = new HashMap<>();

        PersonaState(long rev) {
            this.rev = rev;
        }
    }

    private final Map<String, PersonaState> personas = new HashMap<>();

    private DedupState() {
    }

    /** Parses stored state; null, blank or invalid input yields an empty state. */
    public static DedupState parse(String json) {
        DedupState state = new DedupState();
        if (json == null || json.trim().isEmpty()) {
            return state;
        }
        try {
            JSONObject root = new JSONObject(json);
            Iterator<?> ids = root.keys();
            while (ids.hasNext()) {
                String id = (String) ids.next();
                JSONObject p = root.optJSONObject(id);
                if (p == null || !p.has("rev")) {
                    continue;
                }
                PersonaState ps = new PersonaState(p.getLong("rev"));
                JSONObject sent = p.optJSONObject("sent");
                if (sent != null) {
                    Iterator<?> senders = sent.keys();
                    while (senders.hasNext()) {
                        String s = (String) senders.next();
                        ps.sent.put(normalize(s), sent.getLong(s));
                    }
                }
                state.personas.put(id, ps);
            }
        } catch (JSONException e) {
            return new DedupState();
        }
        return state;
    }

    public String toJson() {
        try {
            JSONObject root = new JSONObject();
            for (Map.Entry<String, PersonaState> e : personas.entrySet()) {
                JSONObject sent = new JSONObject();
                for (Map.Entry<String, Long> s : e.getValue().sent.entrySet()) {
                    sent.put(s.getKey(), s.getValue().longValue());
                }
                JSONObject p = new JSONObject();
                p.put("rev", e.getValue().rev);
                p.put("sent", sent);
                root.put(e.getKey(), p);
            }
            return root.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** True if the sender got a reply from this persona (same rev) less than {@code cache} ago. */
    public boolean alreadySent(String identityId, long rev, String sender, Instant now, Duration cache) {
        return sentAt(identityId, rev, sender, now, cache).isPresent();
    }

    /** When this persona (same rev) last replied to the sender, if less than {@code cache} ago. */
    public Optional<Instant> sentAt(String identityId, long rev, String sender, Instant now, Duration cache) {
        PersonaState ps = personas.get(identityId);
        if (ps == null || ps.rev != rev) {
            return Optional.empty();
        }
        Long sentAt = ps.sent.get(normalize(sender));
        if (sentAt == null || expired(sentAt, now, cache)) {
            return Optional.empty();
        }
        return Optional.of(Instant.ofEpochMilli(sentAt));
    }

    /** Records a reply, prunes expired entries of all personas and caps the size. */
    public void record(String identityId, long rev, String sender, Instant now, Duration cache) {
        PersonaState ps = personas.get(identityId);
        if (ps == null || ps.rev != rev) {
            ps = new PersonaState(rev);
            personas.put(identityId, ps);
        }
        ps.sent.put(normalize(sender), now.toEpochMilli());
        Iterator<PersonaState> it = personas.values().iterator();
        while (it.hasNext()) {
            PersonaState p = it.next();
            p.sent.values().removeIf(t -> expired(t, now, cache));
            if (p.sent.isEmpty()) {
                it.remove();
            }
        }
        int excess = size() - MAX_SENDERS;
        if (excess > 0) {
            dropOldest(excess);
        }
    }

    /** Number of senders kept over all personas. */
    public int size() {
        int n = 0;
        for (PersonaState p : personas.values()) {
            n += p.sent.size();
        }
        return n;
    }

    private void dropOldest(int count) {
        final class Ref {
            final PersonaState persona;
            final String sender;
            final long sentAt;

            Ref(PersonaState persona, String sender, long sentAt) {
                this.persona = persona;
                this.sender = sender;
                this.sentAt = sentAt;
            }
        }
        List<Ref> all = new ArrayList<>();
        for (PersonaState p : personas.values()) {
            for (Map.Entry<String, Long> e : p.sent.entrySet()) {
                all.add(new Ref(p, e.getKey(), e.getValue()));
            }
        }
        all.sort((x, y) -> Long.compare(x.sentAt, y.sentAt));
        for (Ref r : all.subList(0, count)) {
            r.persona.sent.remove(r.sender);
        }
        personas.values().removeIf(p -> p.sent.isEmpty());
    }

    private static boolean expired(long sentMillis, Instant now, Duration cache) {
        return now.toEpochMilli() - sentMillis >= cache.toMillis();
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.length() >= 2 && s.startsWith("<") && s.endsWith(">")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        return s;
    }
}
