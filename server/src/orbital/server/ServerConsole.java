package orbital.server;

import arc.*;
import arc.util.*;
import arc.util.CommandHandler.*;
import org.jline.reader.*;
import org.jline.reader.impl.completer.*;
import org.jline.terminal.*;

import java.util.*;

import static arc.util.Log.*;

/** Terminal input of the dedicated server: line reading (JLine or plain stdin) and command dispatch feedback. */
public class ServerConsole{
    private final CommandHandler handler;

    boolean hasTerminal = false;
    LineReader lineReader;
    String suggested;

    public ServerConsole(CommandHandler handler){
        this.handler = handler;
    }

    /** Builds the line reader; must be called after commands are registered so completion knows them. */
    public void init(){
        lineReader = LineReaderBuilder.builder().completer(new StringsCompleter(handler.getCommandList().map(c -> c.text))).build();
        hasTerminal = !(Terminal.TYPE_DUMB.equals(lineReader.getTerminal().getType()) || Terminal.TYPE_DUMB_COLOR.equals(lineReader.getTerminal().getType()));
    }

    /** The blocking stdin loop; run it on its own daemon thread. */
    public Runnable inputLoop(){
        return () -> {
            if(!hasTerminal){
                Scanner scan = new Scanner(System.in);
                while(scan.hasNext()){
                    String line = scan.nextLine();
                    Core.app.post(() -> handleCommandString(line));
                }
            }else{
                while(true){
                    try{
                        String line = lineReader.readLine("> ");
                        if(!line.isEmpty()){
                            Core.app.post(() -> handleCommandString(line));
                        }
                    }catch(EndOfFileException | UserInterruptException e){
                        Core.app.exit();
                    }catch(Exception e){
                        Core.app.post(() -> { throw new ArcRuntimeException(e); });
                    }
                }
            }
        };
    }

    public void handleCommandString(String line){
        CommandResponse response = handler.handleMessage(line);

        if(response.type == ResponseType.unknownCommand){

            int minDst = 0;
            Command closest = null;

            for(Command command : handler.getCommandList()){
                int dst = Strings.levenshtein(command.text, response.runCommand);
                if(dst < 3 && (closest == null || dst < minDst)){
                    minDst = dst;
                    closest = command;
                }
            }

            if(closest != null && !closest.text.equals("yes")){
                err("Command not found. Did you mean \"" + closest.text + "\"?");
                suggested = line.replace(response.runCommand, closest.text);
            }else{
                err("Invalid command. Type 'help' for help.");
            }
        }else if(response.type == ResponseType.fewArguments){
            err("Too few command arguments. Usage: " + response.command.text + " " + response.command.paramText);
        }else if(response.type == ResponseType.manyArguments){
            err("Too many command arguments. Usage: " + response.command.text + " " + response.command.paramText);
        }else if(response.type == ResponseType.valid){
            suggested = null;
        }
    }
}
