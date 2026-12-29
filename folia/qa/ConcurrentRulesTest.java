package qa;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.Executors;
import rolano.interaction.rules.ServerIncoming;

/** Exercises concurrent independently owned player rules, not world access. */
public class ConcurrentRulesTest {
  public static void main(String[] args) throws Exception {
    var dir = Files.createTempDirectory("interaction-folia-rules");
    try {
      var store = new ServerIncoming(dir);
      var workers = Executors.newFixedThreadPool(8);
      var futures = new ArrayList<java.util.concurrent.Future<Integer>>();
      for (int player = 0; player < 64; player++) {
        UUID id = UUID.randomUUID();
        futures.add(workers.submit(() -> {
          int checked = 0;
          for (int i=0; i<10; i++) {
            require(store.command(id,new String[]{"restrict","kiss","global"}).success()); checked++;
            require(store.command(id,new String[]{"permit","kiss","Friend"}).success()); checked++;
            require(store.blocks(id,"Stranger","kiss")); checked++;
            require(!store.blocks(id,"Friend","kiss")); checked++;
            store.forget(id);
            require(store.blocks(id,"Stranger","kiss")); checked++;
            require(!store.blocks(id,"Friend","kiss")); checked++;
            require(store.command(id,new String[]{"incoming","reset"}).success()); checked++;
            store.forget(id);
            require(!store.blocks(id,"Stranger","kiss")); checked++;
          }
          return checked;
        }));
      }
      workers.shutdown();
      int checks=0;for(var f:futures)checks+=f.get();
      System.out.println("CONCURRENT_RULES_PASS "+checks);
    } finally {
      try(var fs=Files.walk(dir)){ for(var f:fs.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f); }
    }
  }
  static void require(boolean test){if(!test)throw new AssertionError();}
}
