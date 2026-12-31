package orbital.game.moba;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/** Standalone deterministic batch. Arguments are the output directory and optional seeds. */
public final class MobaReplay{
    public static void main(String[] args) throws IOException{
        Path dir = Files.createDirectories(Path.of(args[0]));
        long[] seeds = args.length == 1 ? new long[]{42, 77} :
            Arrays.stream(args).skip(1).mapToLong(Long::parseLong).toArray();
        for(long seed : seeds){
            Path a = dir.resolve(seed + "-1.csv"), b = dir.resolve(seed + "-2.csv");
            run(seed, a);
            run(seed, b);
            if(Files.mismatch(a, b) != -1) throw new AssertionError("Reprodução divergente " + seed);
        }
    }

    private static void run(long seed, Path path) throws IOException{
        MobaMatch m = new MobaMatch(MobaMap.standard(), seed);
        // A diagnostic watchdog only. Never assign a winner if a run stalls.
        long[] nanos = new long[330000];
        int ticks = 0, from = 0, next = 120;
        try(BufferedWriter out = Files.newBufferedWriter(path);
            PrintWriter perf = new PrintWriter(Files.newBufferedWriter(Path.of(path + ".perf")))){
            out.write("seconds,team,lane,alive,waiting,born,lost,towersLost,levels,items,kills,deaths,captures,sentBoth,firstFight,firstDeath,firstObjective,end,winner,state\n");
            perf.println("seconds,p95ns,maxNs,usedHeapBytes");
            while(!m.over){
                if(ticks == nanos.length) throw new AssertionError("Partida sem conclusão " + path);
                long start = System.nanoTime();
                m.update(MobaMatch.stepSeconds);
                nanos[ticks++] = System.nanoTime() - start;
                if(m.time < next && !m.over) continue;
                snapshot(m, out);
                out.flush();
                Arrays.sort(nanos, from, ticks);
                Runtime rt = Runtime.getRuntime();
                perf.println(m.time + "," + nanos[from + (int)Math.ceil((ticks - from) * .95) - 1] +
                    "," + nanos[ticks - 1] + "," + (rt.totalMemory() - rt.freeMemory()));
                perf.flush();
                from = ticks;
                next += 120;
            }
        }
        System.out.println(path + " " + m.time + " winner=" + m.winner);
    }

    private static void snapshot(MobaMatch m, BufferedWriter out) throws IOException{
        String end = !m.over ? "playing" : m.structures.stream().anyMatch(s -> s.isCore && !s.alive)
            ? "core" : m.winner < 0 ? "draw" : "score";
        var stats = m.metrics;
        int state = 1;
        for(var e : m.entities) state = 31 * state + Objects.hash(e.id, e.alive, e.x, e.y, e.hp, e.cooldown);
        for(int team = 0; team < 2; team++){
            var roster = m.teams[team];
            String levels = Arrays.stream(roster).map(c -> "" + c.level).collect(Collectors.joining("/"));
            String items = Arrays.stream(roster).map(c -> "" + c.items.size()).collect(Collectors.joining("/"));
            int kills = 0, deaths = 0, captures = 0;
            for(var c : roster){
                kills += c.kills;
                deaths += c.deaths;
                captures += c.bot.captures;
            }
            for(int lane = 0; lane < 3; lane++){
                int alive = 0;
                for(var u : m.minions) if(u.alive && u.team == team && u.lane == lane) alive++;
                if(alive != stats.born[team][lane] - stats.lost[team][lane]) throw new AssertionError("Censo de tropas");
                out.write(m.time + "," + team + "," + lane + "," + alive + "," + m.waitingMinions(team, lane)
                    + "," + stats.born[team][lane] + "," + stats.lost[team][lane] + "," + m.towersDestroyed(team)
                    + "," + levels + "," + items + "," + kills + "," + deaths + "," + captures + "," + m.reinforcementsSent
                    + "," + stats.firstFight + "," + stats.firstDeath + "," + stats.firstObjective + "," + end + "," + m.winner + "," + state + "\n");
            }
        }
    }
}
