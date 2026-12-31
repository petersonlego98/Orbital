package orbital.game.moba;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import orbital.game.moba.MobaMatch.*;

/** Headless observation, one sample per simulated second. Categories describe proximity, not causality. */
public final class MobaTraffic{
    private record Sample(float x, float y, int seconds){}

    private static String nearby(MobaMatch game, Minion m){
        if(m.aiming) return "combat";
        for(Minion other : game.minions){
            if(other == m || !other.alive || other.team != m.team || other.lane != m.lane) continue;
            if((other.p - m.p) * (m.team == 0 ? 1 : -1) < 0) continue;
            if(Math.hypot(other.x - m.x, other.y - m.y) <= other.radius + m.radius + 1) return "ally";
        }
        float[][] points = game.map.lane((int)m.lane).points;
        for(int i = 1; i < points.length - 1; i++){
            if(Math.hypot(points[i][0] - m.x, points[i][1] - m.y) < 6) return "bend";
        }
        return "other";
    }

    private static boolean nearTower(MobaMatch game, Minion m){
        for(Structure s : game.structures){
            if(s.isTower && s.alive && s.team == m.team && Math.hypot(s.x - m.x, s.y - m.y) < 12) return true;
        }
        return false;
    }

    public static void main(String[] args) throws IOException{
        Path dir = Files.createDirectories(Path.of(args[0]));
        for(int seed : new int[]{42, 77}){
            MobaMatch game = new MobaMatch(MobaMap.standard(), seed);
            Map<Integer, Sample> last = new HashMap<>();
            try(PrintWriter stops = new PrintWriter(Files.newBufferedWriter(dir.resolve(seed + "-stops.csv")));
                PrintWriter flow = new PrintWriter(Files.newBufferedWriter(dir.resolve(seed + "-flow.csv")))){
                stops.println("time,id,team,lane,x,y,stationarySeconds,context,friendlyTower");
                flow.println("time,team,lane,queued,born,lost,shotsInFlight");
                for(int second = 1; second <= 600 && !game.over; second++){
                    for(int i = 0; i < 30; i++) game.update(MobaMatch.stepSeconds);
                    for(int team = 0; team < 2; team++) for(int lane = 0; lane < 3; lane++){
                        flow.println(game.time + "," + team + "," + lane + "," + game.waitingMinions(team, lane)
                            + "," + game.metrics.born[team][lane] + "," + game.metrics.lost[team][lane] + "," + game.projectiles.size());
                    }
                    Map<Integer, Sample> current = new HashMap<>();
                    for(Minion m : game.minions){
                        if(!m.alive) continue;
                        Sample prev = last.get(m.id);
                        int duration = prev != null && Math.hypot(m.x - prev.x, m.y - prev.y) < 0.1 ? prev.seconds + 1 : 0;
                        current.put(m.id, new Sample(m.x, m.y, duration));
                        if(duration > 0) stops.println(game.time + "," + m.id + "," + m.team + "," + m.lane
                            + "," + m.x + "," + m.y + "," + duration + "," + nearby(game, m) + "," + nearTower(game, m));
                    }
                    last = current;
                }
            }
        }
    }
}
