package qa;
import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
/** Real player entities, safe regional setup, no fake plugin messages. */
public final class InteractionQA extends JavaPlugin {
 private boolean folia;
 @Override public void onEnable(){try{Class.forName("io.papermc.paper.threadedregions.RegionizedServer");folia=true;}catch(ClassNotFoundException ignored){}}
 void run(Player p,Runnable r){Runnable checked=()->{try{r.run();}catch(Throwable t){getLogger().severe("QA_FAIL "+t);t.printStackTrace();}};if(folia)p.getScheduler().run(this,a->checked.run(),null);else Bukkit.getScheduler().runTask(this,checked);}
 @Override public boolean onCommand(CommandSender c,Command cmd,String label,String[] a){if(a.length<3)return false;Player p=Bukkit.getPlayerExact(a[1]);if(p==null){getLogger().severe("QA_FAIL no player "+a[1]);return true;}switch(a[0]){
  case "place"->{int x=Integer.parseInt(a[2]),z=Integer.parseInt(a[3]);run(p,()->{var target=new Location(p.getWorld(),x+.5,100,z+.5,0,0);p.teleportAsync(target).whenComplete((ok,error)->run(p,()->{if(error!=null||!Boolean.TRUE.equals(ok))throw new AssertionError("teleport failed");World w=p.getWorld();for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++){w.getBlockAt(x+dx,99,z+dz).setType(Material.STONE,false);for(int y=100;y<=103;y++)w.getBlockAt(x+dx,y,z+dz).setType(Material.AIR,false);}p.setVelocity(new Vector());p.setGameMode(GameMode.SURVIVAL);p.setInvulnerable(true);getLogger().info("QA_PLACED "+p.getName()+" "+x+" "+z);}));});}
  case "hide","show"->{Player t=Bukkit.getPlayerExact(a[2]);run(p,()->{if(folia&&!Bukkit.isOwnedByCurrentRegion(t))throw new AssertionError("hide/show foreign region");if(a[0].equals("hide"))p.hidePlayer(this,t);else p.showPlayer(this,t);getLogger().info("QA_"+a[0].toUpperCase()+" "+p.getName()+" "+t.getName());});}
  case "check"->{Player local=Bukkit.getPlayerExact(a[2]),remote=Bukkit.getPlayerExact(a[3]);run(p,()->{if(folia&&(!Bukkit.isOwnedByCurrentRegion(p)||!Bukkit.isOwnedByCurrentRegion(local)||Bukkit.isOwnedByCurrentRegion(remote)))throw new AssertionError("not distinct region ownership");getLogger().info("QA_REGIONS "+p.getName()+" "+Thread.currentThread().getName()+" "+(folia?"distinct":"paper"));});}
  case "gamemode"->run(p,()->{p.setGameMode(GameMode.valueOf(a[2]));getLogger().info("QA_MODE "+p.getName()+" "+a[2]);});
  case "mount"->run(p,()->{if(p.isInsideVehicle()){p.getVehicle().remove();} else {EntityType t;try{t=EntityType.valueOf("OAK_BOAT");}catch(IllegalArgumentException ex){t=EntityType.valueOf("BOAT");}var boat=p.getWorld().spawnEntity(p.getLocation(),t);boat.addPassenger(p);if(!p.isInsideVehicle())throw new AssertionError("not mounted");}getLogger().info("QA_MOUNT "+p.getName()+" "+p.isInsideVehicle());});
  case "wall"->run(p,()->{int x=p.getLocation().getBlockX(),z=p.getLocation().getBlockZ()+1;Material m=a[2].equals("on")?Material.STONE:Material.AIR;for(int y=100;y<=102;y++)p.getWorld().getBlockAt(x,y,z).setType(m,false);getLogger().info("QA_WALL "+a[2]);});
 }return true;}
}
