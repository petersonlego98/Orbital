#define LIGHTS 4

uniform sampler2D u_texture;
uniform sampler2D u_detailmap;
uniform sampler2D u_shadowmap;
//same matrix as u_trans; a shared name would need the same precision in both stages
uniform mat4 u_rot;
uniform vec3 u_campos;
uniform vec3 u_lightdir;
uniform vec3 u_sun;
uniform vec3 u_tint;
uniform vec3 u_rim;
uniform vec4 u_lights[LIGHTS];
uniform vec4 u_lightcolors[LIGHTS];
//detail strength, detail scale, gloss exponent, gloss strength
uniform vec4 u_surface;
uniform float u_flash;
uniform float u_glow;
uniform float u_alpha;
uniform float u_shadow;
uniform float u_haze;
uniform float u_dissolve;

varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_world;
varying vec3 v_shadow;
varying vec2 v_texCoords;
varying float v_ao;

float lit(vec2 uv, float depth){
    vec4 code = texture2D(u_shadowmap, uv);
    return step(depth, dot(code.rgb, vec3(1.0, 1.0 / 255.0, 1.0 / 65025.0)));
}

float sunlight(float slope){
    if(u_shadow <= 0.0) return 1.0;
    vec2 edge = abs(v_shadow.xy - 0.5);
    if(max(edge.x, edge.y) > 0.49 || v_shadow.z > 0.99) return 1.0;
    float depth = v_shadow.z - mix(0.012, 0.003, slope);
    float texel = 1.2 / 1024.0;
    float sum = lit(v_shadow.xy, depth)
        + lit(v_shadow.xy + vec2(texel, texel * 0.4), depth) + lit(v_shadow.xy + vec2(-texel * 0.4, texel), depth)
        + lit(v_shadow.xy + vec2(-texel, -texel * 0.4), depth) + lit(v_shadow.xy + vec2(texel * 0.4, -texel), depth);
    //fades out at the border of the map, where casters are missing
    return mix(sum / 5.0, 1.0, smoothstep(0.4, 0.49, max(edge.x, edge.y)));
}

void main(){
    vec3 local = normalize(v_normal);
    float height = 0.5;

    //triplanar relief: the models carry no normal map
    if(u_surface.x > 0.0 || u_dissolve > 0.0){
        vec3 w = local * local;
        w *= w;
        w /= w.x + w.y + w.z;
        vec3 p = v_local * u_surface.y;
        vec3 tx = texture2D(u_detailmap, p.yz).rgb, ty = texture2D(u_detailmap, p.xz).rgb, tz = texture2D(u_detailmap, p.xy).rgb;
        height = dot(vec3(tx.b, ty.b, tz.b), w);
        vec2 gx = (tx.rg - 0.5) * w.x, gy = (ty.rg - 0.5) * w.y, gz = (tz.rg - 0.5) * w.z;
        local = normalize(local - u_surface.x * 2.0 * vec3(gy.x + gz.x, gx.x + gz.y, gx.y + gy.y));
    }

    float ember = 0.0;
    if(u_dissolve > 0.0){
        float left = height - u_dissolve * 1.1 + 0.05;
        if(left < 0.0) discard;
        ember = 1.0 - smoothstep(0.0, 0.14, left);
    }

    vec3 base = texture2D(u_texture, v_texCoords).rgb * u_tint;
    base *= 1.0 + (height - 0.5) * min(u_surface.x, 1.0) * 1.1;
    vec3 normal = normalize((u_rot * vec4(local, 0.0)).xyz);
    vec3 toEye = u_campos - v_world;
    float dist = length(toEye);
    vec3 eye = toEye / dist;

    float facing = max(dot(normal, u_lightdir), 0.0);
    float sun = facing * sunlight(facing);
    float ao = v_ao * v_ao * 0.45 + v_ao * 0.55;
    vec3 light = mix(vec3(0.23, 0.18, 0.33), vec3(0.42, 0.49, 0.66), normal.y * 0.5 + 0.5) * ao + u_sun * sun * mix(ao, 1.0, 0.6);

    vec3 extra = vec3(0.0);
    for(int i = 0; i < LIGHTS; i++){
        vec3 to = u_lights[i].xyz - v_world;
        float fall = clamp(1.0 - dot(to, to) * u_lights[i].w, 0.0, 1.0);
        extra += u_lightcolors[i].rgb * fall * fall * (0.35 + 0.65 * max(dot(normal, normalize(to)), 0.0));
    }

    //several lights at once would wash out the colours
    light += extra / (1.0 + max(extra.r, max(extra.g, extra.b)) * 0.8);

    //lamps and energy lines are the saturated texels of the sprites
    float high = max(base.r, max(base.g, base.b));
    float low = min(base.r, min(base.g, base.b));
    float lamp = min(smoothstep(0.25, 0.5, high - low) * u_glow, 1.0);

    vec3 color = base * mix(light, vec3(1.35), lamp);

    float edge = pow(1.0 - max(dot(normal, eye), 0.0), 3.0);
    vec3 bounce = reflect(-eye, normal);
    vec3 sky = mix(vec3(0.07, 0.04, 0.13), vec3(0.20, 0.30, 0.52), bounce.y * 0.5 + 0.5);
    float spec = pow(max(dot(normal, normalize(u_lightdir + eye)), 0.0), u_surface.z) * sun;
    color += u_surface.w * (u_sun * spec + sky * (0.18 + edge * 0.8) * ao) * (0.4 + high);
    color += u_rim * edge * (0.4 + 0.6 * ao);

    //rolls off near white, or the bloom swallows the shape
    color /= 1.0 + max(max(color.r, max(color.g, color.b)) - 0.7, 0.0) * 0.75;

    //far scenery sinks into the nebula
    color = mix(color, vec3(0.055, 0.045, 0.115), u_haze * smoothstep(70.0, 260.0, dist));
    color = mix(color, vec3(1.0), u_flash) + vec3(1.0, 0.45, 0.2) * ember * 2.0;
    gl_FragColor = vec4(color, u_alpha);
}
