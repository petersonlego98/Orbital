#define HIGHP
//landscape around the launch pad
uniform sampler2D u_detailmap;
//floors of the sector: ground, heights, depths
uniform sampler2D u_floor0;
uniform sampler2D u_floor1;
uniform sampler2D u_floor2;
uniform vec3 u_campos;
uniform vec3 u_lightdir;
uniform vec3 u_low;
uniform vec3 u_mid;
uniform vec3 u_high;
uniform vec3 u_fog;
//distance where the haze takes over, radius of the landscape, sea level, time
uniform vec4 u_range;
//light of the engines: place and strength
uniform vec4 u_flame;
//molten cracks, glitter, glowing veins
uniform vec3 u_matter;

varying vec3 v_world;
varying vec3 v_normal;
varying vec3 v_masks;

void main(){
    vec2 at = v_world.xz;
    vec3 far = texture2D(u_detailmap, at * 0.011).rgb;
    vec3 near = texture2D(u_detailmap, at * 0.057 + 0.37).rgb;
    vec3 tiny = texture2D(u_detailmap, at * 0.21).rgb;
    float relief = far.b * 0.45 + near.b * 0.35 + tiny.b * 0.20;
    vec2 slope = (far.rg - 0.5) * 0.5 + (near.rg - 0.5) * 0.7 + (tiny.rg - 0.5) * 0.45;
    vec3 toEye = u_campos - v_world;
    float dist = length(toEye);
    vec3 eye = toEye / dist;

    float sea = 1.0 - smoothstep(u_range.z - 0.10, u_range.z + 0.30, v_world.y + (relief - 0.5) * 0.5);
    vec3 normal = normalize(vec3(v_normal.x - slope.x * 0.6, v_normal.y, v_normal.z - slope.y * 0.6));
    float tone = v_masks.r + (relief - 0.5) * 0.75;
    vec3 tint = mix(mix(u_low, u_mid, smoothstep(0.10, 0.55, tone)), u_high, smoothstep(0.58, 1.0, tone));
    //the same floor tiles of the sector map, changing from one to another at the edges of the tiles (4.5 units)
    vec2 tile = at / 4.5;
    vec2 cell = (floor(tile) + 0.5) * 4.5;
    float spots = texture2D(u_detailmap, cell * 0.006).b * 0.6 + texture2D(u_detailmap, cell * 0.023 + 0.21).b * 0.4;
    float pick = v_masks.r + (spots - 0.5) * 1.3;
    vec3 base = texture2D(u_floor0, tile / 8.0).rgb;
    base = mix(base, texture2D(u_floor1, tile / 8.0).rgb, step(0.60, pick));
    base = mix(base, texture2D(u_floor2, tile / 8.0).rgb, step(pick, 0.27));
    base = mix(base, tint, 0.16);
    //steep faces show the bare rock
    base = mix(base, u_low * 1.15, smoothstep(0.80, 0.45, v_normal.y) * 0.45);
    base *= 0.86 + relief * 0.28;

    vec3 glow = vec3(0.0);
    float cracks = 1.0 - smoothstep(0.0, 0.10, abs(v_masks.g - 0.5 + (relief - 0.5) * 0.35));
    cracks *= 1.0 - v_masks.b;
    float beat = 0.7 + 0.3 * sin(u_range.w * 1.1 + relief * 22.0);
    glow += vec3(1.0, 0.30, 0.05) * cracks * u_matter.x * beat * 1.5;
    glow += u_high * pow(cracks, 2.0) * u_matter.z * beat * 0.8;

    if(sea > 0.0){
        vec2 drift = vec2(u_range.w * 0.011, u_range.w * 0.007);
        vec2 ripple = texture2D(u_detailmap, at * 0.045 + drift).rg + texture2D(u_detailmap, at * 0.083 - drift * 1.4).rg - 1.0;
        normal = normalize(mix(normal, vec3(ripple.x * 0.42, 1.0, ripple.y * 0.42), sea));
        float shore = smoothstep(0.35, 0.95, sea) * (1.0 - smoothstep(0.95, 1.0, sea));
        base = mix(base, mix(u_low, vec3(0.04, 0.34, 0.42), 0.5) + shore * 0.35, sea);
    }

    float facing = max(dot(normal, u_lightdir), 0.0);
    vec3 light = mix(vec3(0.16, 0.16, 0.24), vec3(0.34, 0.40, 0.52), normal.y * 0.5 + 0.5) + vec3(1.02, 0.93, 0.80) * facing;
    float mirror = max(dot(normal, normalize(u_lightdir + eye)), 0.0);
    float shine = sea * 0.9 + u_matter.y * (0.25 + smoothstep(0.62, 0.80, tiny.b) * 1.1) * (1.0 - sea);

    vec3 toFlame = u_flame.xyz - v_world;
    float reach = dot(toFlame, toFlame);
    float fire = u_flame.w / (1.0 + reach * 0.012) * (0.25 + 0.75 * max(dot(normal, toFlame / sqrt(reach + 0.001)), 0.0));
    light += vec3(1.0, 0.58, 0.26) * fire;

    vec3 color = base * light + vec3(1.0, 0.93, 0.80) * pow(mirror, 48.0) * shine + u_fog * pow(1.0 - max(dot(normal, eye), 0.0), 4.0) * sea * 0.5 + glow;
    float haze = 1.0 - exp(-pow(dist / u_range.x, 2.0));
    color = mix(color, u_fog, haze);
    gl_FragColor = vec4(color, 1.0 - smoothstep(0.72, 0.98, length(at) / u_range.y));
}
