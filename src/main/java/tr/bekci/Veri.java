package tr.bekci;

import org.bukkit.block.Block;
import org.bukkit.Location;
import java.util.*;

/** Bir oyuncunun geçici takip bilgileri. */
final class Veri {
    final Map<String, Integer> ihlal = new HashMap<>();
    final Map<String, Long> sonUyari = new HashMap<>();

    long muafBitis;          // bu zamana kadar hareket kontrolü yok
    long buzBitis;
    int havada, suUstu;
    double dusus;
    long sonDususHasari;
    long pencereBasi;
    double yatayToplam;

    Block kazilan;
    long kazmaBasi;
    double kazmaBeklenen;

    final Deque<Long> vuruslar = new ArrayDeque<>();
    final Deque<Long> kirmalar = new ArrayDeque<>();
    final Deque<Long> koymalar = new ArrayDeque<>();
    final Deque<Long> damarlar = new ArrayDeque<>();
    Location sonMaden;

    /** Kayan zaman penceresine olay ekler, penceredeki sayıyı döner. */
    static int say(Deque<Long> kuyruk, long pencereMs) {
        long simdi = System.currentTimeMillis();
        kuyruk.addLast(simdi);
        while (simdi - kuyruk.peekFirst() > pencereMs) kuyruk.removeFirst();
        return kuyruk.size();
    }
}
