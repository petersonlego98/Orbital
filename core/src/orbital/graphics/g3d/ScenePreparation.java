package orbital.graphics.g3d;

import orbital.type.Planet;

public final class ScenePreparation{
    private static Planet target;
    private static long next;
    private static final DetailPreparation detail = new DetailPreparation();
    private static final int stages = 7;
    private static int step;

    private ScenePreparation(){}

    public static void update(Planet planet){
        if(planet != target){
            if(planet == null){
                detail.discard();
            }else if(step == 0 && !detail.busy()){
                // Start only the CPU decode. Keep uploads on demand or in the normal schedule.
                detail.advance(true);
            }
            target = planet;
            CampaignGeometry.reset(planet);
            next = System.nanoTime() + 750_000_000L;
        }
        if(planet == null || (CampaignGeometry.finished() && step >= stages)) return;
        long now = System.nanoTime();
        if(now - next < 0) return;
        CampaignGeometry.advance();
        // Assets already shared by the renderer. Space out their first uploads.
        if(step < stages){
            var probe = orbital.diagnostics.StabilityProbe.active;
            long before = probe == null ? 0 : System.nanoTime();
            if(step < 2 && !detail.advance(step == 0)) return;
            switch(step){
                case 2 -> Model3D.prepareSurface();
                case 3 -> Models3D.voyage("cargo");
                case 4 -> Models3D.voyage("pad");
                case 5 -> Models3D.voyage("depot");
                case 6 -> VoyageGround.prepareShader();
            }
            if(probe != null){
                long elapsed = System.nanoTime() - before;
                probe.prepTimes[step] = elapsed / 1000;
                probe.prepSteps++;
                probe.prepMax = Math.max(probe.prepMax, elapsed);
            }
            step++;
            next = System.nanoTime() + 200_000_000L;
        }
    }

    static void prepareCorona(){
        if(step != 0 || !detail.busy() || Model3D.detailReady(true)) return;
        detail.advance(true);
        var probe = orbital.diagnostics.StabilityProbe.active;
        if(probe != null) probe.coronaDecoded = Model3D.detailReady(true);
    }

    public static void clear(){
        detail.discard();
        CampaignGeometry.reset(null);
        target = null;
        step = 0;
    }
}
