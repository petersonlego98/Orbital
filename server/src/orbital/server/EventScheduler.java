package orbital.server;

import arc.*;
import arc.files.*;
import arc.struct.ObjectMap;
import arc.util.*;
import arc.util.serialization.Jval;
import orbital.Vars;

import java.time.*;
import java.time.format.*;
import java.util.*;

import static orbital.Vars.*;

/**
 * Agenda de eventos do servidor: o administrador escolhe o dia e a hora de inicio de cada evento
 * em {@code config/events.json} e o servidor dispara o comando configurado (por exemplo
 * {@code host-br}) quando chega a hora, encerrando-o ao fim da duracao.
 *
 * <p>O arquivo e relido sozinho quando muda (verificacao a cada 5 s) e pelo comando
 * {@code events reload}. O estado (iniciado/encerrado) fica em {@code config/events-state.json},
 * separado da agenda para nao conflitar com edicoes feitas pelo administrador.</p>
 *
 * <p>Regras: a janela do evento e {@code [start, start + durationMinutes)}. Um evento que chega
 * ao fim sem nunca ter iniciado (servidor desligado) e registrado como perdido e nao roda. Se o
 * servidor reiniciar dentro da janela, o evento inicia ao subir. Reagendar o {@code start} zera o
 * estado daquele evento, permitindo que ele rode de novo.</p>
 */
public final class EventScheduler{
    private static final String TAG = "[events]";
    private static final long checkIntervalMs = 5_000L;
    /** Instance name of this server process; two instances can share the agenda on the SSD. */
    private static final String instance = System.getProperty("orbital.instance", "a").trim().isEmpty()
        ? "a" : System.getProperty("orbital.instance", "a").trim();

    private final List<ScheduledEvent> agenda = new ArrayList<>();
    private final Map<String, EventState> states = new HashMap<>();
    private long lastCheck = 0;
    private long lastAgendaModified = -1;
    private long lastStateModified = -1;

    private static final class ScheduledEvent{
        String id = "";
        String name = "";
        String startText = "";
        long startAt = -1;
        int durationMinutes = 0;
        String command = "host-br";
        boolean enabled = true;
        String error = "";
    }

    private static final class EventState{
        long startAt = -1;
        long startedAt = -1;
        long endedAt = -1;
        long skippedAt = -1;
    }

    public EventScheduler(){
        loadState();
        reload();
    }

    /** Files --------------------------------------------------------------- */

    //The agenda lives on the SSD (config/events.json) even when the server runs from a RAM
    //working directory: -Dorbital.events.file points to it. Without the property it stays next
    //to the server data directory as before.
    private static Fi agendaFile(){
        String custom = System.getProperty("orbital.events.file");
        if(custom != null && !custom.isEmpty()) return new Fi(custom);
        return Core.settings.getDataDirectory().child("events.json");
    }

    private static Fi stateFile(){
        String name = "events-state-" + instance + ".json";
        String custom = System.getProperty("orbital.events.file");
        if(custom != null && !custom.isEmpty()) return new Fi(custom).parent().child(name);
        return Core.settings.getDataDirectory().child(name);
    }

    /** @return the instance name of this process (a or b). */
    public static String instance(){
        return instance;
    }

    /** Reload -------------------------------------------------------------- */

    /** Re-reads {@code events.json}. Invalid entries are kept in the list with an error and skipped. */
    public void reload(){
        Fi file = agendaFile();
        agenda.clear();
        lastAgendaModified = file.exists() ? file.lastModified() : -1;

        if(!file.exists()){
            Log.info("@ no events.json at @; agenda is empty", TAG, file.absolutePath());
            return;
        }

        Jval root;
        try{
            root = Jval.read(file.readString());
        }catch(Throwable t){
            Log.err("@ could not read @: @ (keeping previous agenda)", TAG, file.absolutePath(), t.getMessage());
            return;
        }

        Jval events = root == null ? null : root.get("events");
        if(events == null || !events.isArray()){
            Log.warn("@ @ has no 'events' array", TAG, file.absolutePath());
            return;
        }

        int valid = 0, invalid = 0;
        Set<String> knownIds = new HashSet<>();
        for(Jval entry : events.asArray()){
            //Events of the other instance are simply not ours: ignore them silently.
            String owner = entry.getString("instance", "a").trim();
            if(!owner.isEmpty() && !owner.equalsIgnoreCase(instance)) continue;

            ScheduledEvent event = new ScheduledEvent();
            event.id = entry.getString("id", "").trim();
            event.name = entry.getString("name", "");
            event.startText = entry.getString("start", "").trim();
            event.durationMinutes = Math.max(0, entry.getInt("durationMinutes", 0));
            String command = entry.getString("command", "host-br").trim();
            event.command = command.isEmpty() ? "host-br" : command;
            event.enabled = entry.getBool("enabled", true);

            if(event.id.isEmpty()){
                event.error = "missing id";
                invalid++;
            }else if(!event.id.matches("[a-zA-Z0-9_-]+")){
                event.error = "id must match [a-zA-Z0-9_-]+";
                invalid++;
            }else{
                event.startAt = parseStart(event.startText);
                if(event.startAt < 0){
                    event.error = "invalid start '" + event.startText + "'";
                    invalid++;
                }else{
                    valid++;
                }
            }
            if(!event.error.isEmpty()) Log.warn("@ event '@': @", TAG, event.id, event.error);
            if(!event.id.isEmpty()) knownIds.add(event.id);
            agenda.add(event);
        }
        //Drop state of events that were removed from the agenda, so the state file stays clean.
        if(states.keySet().removeIf(id -> !knownIds.contains(id))) saveState();
        Log.info("@ agenda loaded: @ valid, @ invalid, @ total (instance @)", TAG, valid, invalid, agenda.size(), instance);
    }

    /** Parses ISO-8601 with offset, local date-time (server zone) or a plain date (00:00 server zone). */
    public static long parseStart(String text){
        if(text == null || text.isEmpty()) return -1;
        String value = text.trim();
        try{
            return OffsetDateTime.parse(value).toInstant().toEpochMilli();
        }catch(DateTimeParseException ignored){
        }
        try{
            return LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }catch(DateTimeParseException ignored){
        }
        try{
            return LocalDate.parse(value).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }catch(DateTimeParseException ignored){
        }
        return -1;
    }

    /** State --------------------------------------------------------------- */

    private void loadState(){
        states.clear();
        Fi file = stateFile();
        if(!file.exists()) return;
        lastStateModified = file.lastModified();
        try{
            Jval root = Jval.read(file.readString());
            Jval events = root == null ? null : root.get("events");
            if(events == null || !events.isObject()) return;
            for(ObjectMap.Entry<String, Jval> entry : events.asObject().entries()){
                Jval value = entry.value;
                if(value == null || !value.isObject()) continue;
                EventState state = new EventState();
                state.startAt = value.getLong("startAt", -1);
                state.startedAt = value.getLong("startedAt", -1);
                state.endedAt = value.getLong("endedAt", -1);
                state.skippedAt = value.getLong("skippedAt", -1);
                states.put(entry.key, state);
            }
        }catch(Throwable t){
            Log.warn("@ could not read state file: @", TAG, t.getMessage());
        }
    }

    private void saveState(){
        try{
            Jval root = Jval.newObject();
            Jval events = Jval.newObject();
            for(Map.Entry<String, EventState> entry : states.entrySet()){
                EventState state = entry.getValue();
                Jval value = Jval.newObject();
                value.put("startAt", state.startAt);
                value.put("startedAt", state.startedAt);
                value.put("endedAt", state.endedAt);
                value.put("skippedAt", state.skippedAt);
                events.put(entry.getKey(), value);
            }
            root.put("events", events);
            Fi file = stateFile();
            file.parent().mkdirs();
            file.writeString(root.toString());
            lastStateModified = file.exists() ? file.lastModified() : -1;
        }catch(Throwable t){
            Log.err("@ could not write state file: @", TAG, t.getMessage());
        }
    }

    /** Update -------------------------------------------------------------- */

    /** Called once per server frame by {@link ServerControl}; work is throttled to 5 s. */
    public void update(){
        if(ServerControl.instance == null) return;
        long now = System.currentTimeMillis();
        if(now - lastCheck < checkIntervalMs) return;
        lastCheck = now;

        Fi file = agendaFile();
        long modified = file.exists() ? file.lastModified() : -1;
        if(modified != lastAgendaModified){
            Log.info("@ events.json changed; reloading", TAG);
            reload();
        }

        Fi state = stateFile();
        long stateModified = state.exists() ? state.lastModified() : -1;
        if(stateModified != lastStateModified){
            //Edited by hand while the server runs: pick it up without losing the in-memory agenda.
            loadState();
        }

        tick(now);
    }

    private void tick(long now){
        for(ScheduledEvent event : agenda){
            if(!event.error.isEmpty()) continue;

            EventState state = states.get(event.id);
            if(state != null && state.startAt != event.startAt){
                //Rescheduled by the administrator: forget the old run.
                states.remove(event.id);
                state = null;
            }
            if(state == null){
                state = new EventState();
                state.startAt = event.startAt;
                states.put(event.id, state);
            }

            //The scheduled window decides whether the event may still start; the actual run
            //duration is counted from the moment it really started (a manual start starts "now").
            long windowEnd = event.durationMinutes > 0
                ? event.startAt + event.durationMinutes * 60_000L
                : Long.MAX_VALUE;

            boolean started = state.startedAt > 0;
            boolean ended = state.endedAt > 0;
            boolean skipped = state.skippedAt > 0;

            if(event.enabled && !started && !ended && !skipped && now >= event.startAt){
                if(now >= windowEnd){
                    //The whole window passed while the server was off: do not start a stale event.
                    state.skippedAt = now;
                    Log.warn("@ event '@' missed: its window ended at @", TAG, event.id, formatTime(windowEnd));
                    saveState();
                }else{
                    startEvent(event, state, now);
                }
            }

            if(state.startedAt > 0 && state.endedAt <= 0 && event.durationMinutes > 0
                && now >= state.startedAt + event.durationMinutes * 60_000L){
                endEvent(event, state, now, false);
            }
        }
    }

    private void startEvent(ScheduledEvent event, EventState run, long now){
        if(Vars.state.isGame()){
            run.skippedAt = now;
            Log.warn("@ event '@' is due but the server is already hosting another match; skipping", TAG, event.id);
            saveState();
            return;
        }
        Log.info("@ starting '@' (@): @", TAG, event.id, event.name.isEmpty() ? event.id : event.name, event.command);
        run.startedAt = now;
        saveState();
        runCommand(event.command);
    }

    private void endEvent(ScheduledEvent event, EventState run, long now, boolean manual){
        Log.info("@ event '@' @; stopping the match", TAG, event.id,
            manual ? "stopped manually" : "reached its duration");
        run.endedAt = now;
        saveState();
        if(Vars.state.isGame()) runCommand("stop");
    }

    private void runCommand(String command){
        ServerControl control = ServerControl.instance;
        if(control == null){
            Log.err("@ server control is not available; command '@' not executed", TAG, command);
            return;
        }
        control.console.handleCommandString(command);
    }

    /** Commands ------------------------------------------------------------ */

    /** Manual start from the console/CLI: ignores the scheduled time and starts right now. */
    public void startNow(String id){
        ScheduledEvent event = find(id);
        if(event == null){
            Log.err("@ no event with id '@'", TAG, id);
            return;
        }
        if(!event.error.isEmpty()){
            Log.err("@ event '@' is invalid: @", TAG, event.id, event.error);
            return;
        }
        long now = System.currentTimeMillis();
        EventState run = states.get(event.id);
        if(run == null){
            run = new EventState();
            run.startAt = event.startAt;
            states.put(event.id, run);
        }
        if(run.startedAt > 0 && run.endedAt <= 0){
            Log.info("@ event '@' is already running", TAG, event.id);
            return;
        }
        run.endedAt = -1;
        run.skippedAt = -1;
        startEvent(event, run, now);
    }

    /** Manual stop from the console/CLI: ends the event now and stops the match if one is hosted. */
    public void stopNow(String id){
        ScheduledEvent event = find(id);
        if(event == null){
            Log.err("@ no event with id '@'", TAG, id);
            return;
        }
        long now = System.currentTimeMillis();
        EventState run = states.get(event.id);
        if(run == null || run.startedAt <= 0){
            Log.info("@ event '@' is not running", TAG, event.id);
            return;
        }
        if(run.endedAt > 0){
            Log.info("@ event '@' already ended", TAG, event.id);
            return;
        }
        endEvent(event, run, now, true);
    }

    private ScheduledEvent find(String id){
        for(ScheduledEvent event : agenda){
            if(event.id.equals(id)) return event;
        }
        return null;
    }

    /** Lists the agenda with the current situation of each event. */
    public void list(){
        if(agenda.isEmpty()){
            Log.info("@ no events in @", TAG, agendaFile().absolutePath());
            return;
        }
        long now = System.currentTimeMillis();
        Log.info("@ agenda (@ events):", TAG, agenda.size());
        for(ScheduledEvent event : agenda){
            if(!event.error.isEmpty()){
                Log.info("@ @ | INVALID: @", TAG, event.id, event.error);
                continue;
            }
            EventState state = states.get(event.id);
            String situation;
            if(state != null && state.startedAt > 0 && state.endedAt > 0){
                situation = "concluido em " + formatTime(state.endedAt);
            }else if(state != null && state.startedAt > 0){
                situation = "ATIVO desde " + formatTime(state.startedAt);
            }else if(state != null && state.skippedAt > 0){
                situation = "perdido";
            }else if(!event.enabled){
                situation = "desabilitado";
            }else if(now >= event.startAt){
                situation = "vencido (aguardando proximo ciclo)";
            }else{
                situation = "pendente em " + formatTime(event.startAt);
            }
            String duration = event.durationMinutes > 0 ? event.durationMinutes + " min" : "sem duracao";
            Log.info("@ @ | @ | @ | @ | @ | @", TAG, event.id, formatTime(event.startAt), duration,
                event.command, event.enabled ? "habilitado" : "desabilitado", situation);
        }
    }

    /** Shows the running event and the next pending one. */
    public void status(){
        long now = System.currentTimeMillis();
        ScheduledEvent running = null;
        ScheduledEvent next = null;
        for(ScheduledEvent event : agenda){
            if(!event.error.isEmpty()) continue;
            EventState state = states.get(event.id);
            if(state != null && state.startedAt > 0 && state.endedAt <= 0){
                running = event;
            }
            if(event.enabled && (state == null || (state.startedAt <= 0 && state.endedAt <= 0 && state.skippedAt <= 0))
                && event.startAt > now && (next == null || event.startAt < next.startAt)){
                next = event;
            }
        }
        Log.info("@ hosting=@ | active=@ | next=@", TAG, Vars.state.isGame() ? "yes" : "no",
            running == null ? "none" : running.id,
            next == null ? "none" : next.id + " at " + formatTime(next.startAt));
    }

    private static String formatTime(long millis){
        return DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
            .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis));
    }

    /** Exposed for tests/diagnostics. */
    public int size(){
        return agenda.size();
    }
}
