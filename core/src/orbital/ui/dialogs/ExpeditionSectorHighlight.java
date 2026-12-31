package orbital.ui.dialogs;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import orbital.graphics.*;
import orbital.graphics.g3d.*;
import orbital.type.*;

import static orbital.Vars.*;

final class ExpeditionSectorHighlight implements PlanetRenderer.PlanetInterfaceRenderer{
    private final Sector sector;

    ExpeditionSectorHighlight(Sector sector){
        this.sector = sector;
    }

    @Override
    public void renderOverProjections(Planet planet){
        // The renderer has applied the planet transform and still has depth testing enabled.
        var planets = renderer.planets;
        planets.drawSelection(sector, 1f);
        planets.drawBorders(sector, PlanetRenderer.borderColor, 1f);
        planets.batch.flush(Gl.triangles);
    }

    @Override
    public void renderSectors(Planet planet){}

    @Override
    public void renderProjections(Planet planet){}

    // Single-sector asteroids have no polygon to outline.
    static void drawMarker(float x, float y, float height){
        float stroke = Lines.getStroke();
        Lines.stroke(Math.max(2f, height * 0.012f), Pal.accent);
        Lines.poly(x, y, 6, height * 0.115f, 30f);
        Lines.stroke(stroke);
    }
}
