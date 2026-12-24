package orbital.graphics.g3d;

import java.util.Arrays;

/** Synchronous maxima per render tick. No formatting or GL synchronization while preparing. */
final class MenuPrepTimes{
    enum Stage{ rock, metal, shader, effects, coronaShader, portalUpload, waitTick,
        target, starMesh, surface, planetMesh, planet, corona, ring, portal, release }

    private final long[] maxima = new long[Stage.values().length];
    private Stage stage;
    private long peak;

    void begin(int step){
        stage = switch(step){
            case 0 -> Stage.rock;
            case 1 -> Stage.metal;
            case 2 -> Stage.shader;
            case 3 -> Stage.effects;
            case 4 -> Stage.coronaShader;
            default -> Stage.portalUpload;
        };
    }

    void select(Stage value){
        stage = value;
    }

    void record(long nanos){
        int i = stage.ordinal();
        maxima[i] = Math.max(maxima[i], nanos);
        peak = Math.max(peak, nanos);
    }

    long peak(){
        return peak;
    }

    void clear(){
        Arrays.fill(maxima, 0);
        peak = 0;
    }

    String report(){
        var text = new StringBuilder();
        for(Stage s : Stage.values()){
            text.append(' ').append(s).append('=').append(maxima[s.ordinal()] / 1000);
        }
        return text.toString();
    }
}
