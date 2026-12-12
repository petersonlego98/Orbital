package orbital.graphics.g3d;

import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.noise.*;
import orbital.graphics.*;
import orbital.type.*;

/**
 * Tidally locked world: scorched desert facing its star, ice abyss on the far side and a
 * bloody twilight band along the terminator. With {@link Planet#tidalLock} the star-facing
 * hemisphere is local -Z, so the gradient is baked along that axis and the terminator
 * stays put while the planet orbits.
 */
public class TwilightMesh extends HexMesh{
    static final Color
        desert = Color.valueOf("c97e42"), desertDark = Color.valueOf("8a4f26"),
        ice = Color.valueOf("d8ecff"), iceDark = Color.valueOf("51749e"),
        twilight = Color.valueOf("ff5a26");

    public TwilightMesh(Planet planet, int seed, int divisions){
        super(planet, new HexMesher(){
            @Override
            public float getHeight(Vec3 position){
                return Simplex.noise3d(7 + seed, 4, 0.55, 2.2, 5f + position.x, 5f + position.y, 5f + position.z) * 0.05f;
            }

            @Override
            public void getColor(Vec3 position, Color out){
                float len = position.len();
                //star-facing dot in local space: +1 scorched face, -1 ice abyss, 0 terminator
                float t = len == 0 ? 0 : -position.z / len;
                //wobble the terminator so the band is not a perfect circle
                float wobble = (Simplex.noise3d(11 + seed, 3, 0.6, 3.5, 5f + position.x * 1.7f, 5f + position.y * 1.7f, 5f + position.z * 1.7f) - 0.5f) * 0.35f;
                float x = Mathf.clamp(t + wobble, -1f, 1f);

                out.set(ice).lerp(desert, x * 0.5f + 0.5f);

                float patch = Simplex.noise3d(23 + seed, 2, 0.7, 5f, 5f + position.x * 2.3f, 5f + position.y * 2.3f, 5f + position.z * 2.3f);
                out.lerp(x > 0 ? desertDark : iceDark, Mathf.clamp((patch - 0.35f) * 1.4f, 0f, 0.55f));

                //the ice face gets no direct light: lift it so the red ambient still reads blue-grey
                if(x < 0) out.mul(1.6f);

                //bright band on the terminator (values above 1 feed the planet-view bloom)
                float band = Mathf.clamp(1f - Math.abs(x) / 0.22f, 0f, 1f);
                if(band > 0) out.lerp(twilight, band * band).mul(1f + band * 0.9f);
            }
        }, divisions, Shaders.planet);
    }
}
