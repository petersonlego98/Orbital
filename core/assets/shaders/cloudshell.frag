//cloud layer floating over a world, drawn on its own sphere
uniform vec3 u_lightdir;
//the same direction, in the frame of the layer
uniform vec3 u_sunlocal;
uniform vec3 u_eye;
uniform vec3 u_bright;
uniform vec3 u_shade;
uniform vec4 u_air;
//where clouds start, softness, opacity, lightning
uniform vec4 u_cover;
uniform float u_seed;
uniform float u_time;
varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_color;
varying vec3 v_radial;

void main(){
    vec3 p = normalize(v_local);
    vec3 radial = normalize(v_radial);
    vec3 q = cloudPoint(p, u_air, u_seed, u_time);
    float mass = cloudMass(q);
    float fine = mass * 0.80 + dust(q * 4.4) * 0.14 + dust(q * 9.7) * 0.06;
    float density = smoothstep(u_cover.x, u_cover.x + u_cover.y, fine);

    //thinner towards the sun means this side of the cloud is lit
    float ahead = cloudMass(q + u_sunlocal * vec3(1.0, u_air.y, 1.0) * u_air.x * 0.055);
    float relief = clamp(0.66 + (mass - ahead) * 3.4 - density * 0.10, 0.18, 1.15);
    float day = dot(radial, u_lightdir);
    vec3 color = mix(u_shade, u_bright, relief) * (0.035 + smoothstep(-0.13, 0.42, day));
    color *= mix(vec3(1.35, 0.72, 0.48), vec3(1.0), smoothstep(-0.02, 0.30, day));

    if(u_cover.w > 0.0){
        float flash = lightning(p, u_seed, u_time) * u_cover.w * (1.0 - smoothstep(-0.05, 0.35, day) * 0.85);
        color += vec3(0.62, 0.74, 1.0) * flash * (0.35 + fine * 2.2);
        density = max(density, min(flash * 0.5, 0.6));
    }

    float facing = dot(radial, normalize(u_eye - radial));
    gl_FragColor = vec4(color, density * u_cover.z * smoothstep(0.0, 0.20, facing));
}
