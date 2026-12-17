uniform vec3 u_low;
uniform vec3 u_mid;
uniform vec3 u_high;
uniform vec3 u_lightdir;
uniform vec3 u_eye;
uniform float u_seed;
uniform float u_time;
uniform vec3 u_style;
uniform int u_mode;
uniform int u_close;
//volcanoes: place in the frame of the world, and how strongly each one erupts right now
uniform vec4 u_vents[4];
//cloud layer that throws its shadow here; a zero frequency means there is none
uniform vec4 u_air;
uniform vec4 u_cover;
uniform vec3 u_sunlocal;
uniform float u_airspin;
varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_color;
varying vec3 v_radial;

float terrain(vec3 p){
    float n = dust(p) * 0.55 + dust(p * 2.07) * 0.28 + dust(p * 4.23) * 0.17;
    if(u_close == 1) n += (dust(p * 9.21) - 0.5) * 0.11 + (dust(p * 18.5) - 0.5) * 0.055;
    return n;
}

vec3 palette(float h){
    return mix(mix(u_low, u_mid, smoothstep(0.12, 0.57, h)), u_high, smoothstep(0.53, 0.92, h));
}

void main(){
    vec3 radial = normalize(v_radial);
    vec3 p = normalize(v_local);
    vec3 q = p + vec3(u_seed, 1.7, 0.0);
    float rim = 1.0 - clamp(dot(radial, normalize(u_eye - radial)), 0.0, 1.0);
    float frequency = u_style.x;
    float feature = u_style.y;
    float n = terrain(q * (5.1 * frequency));
    float grain = u_close == 1 ? dust(p * 168.0) - 0.5 : 0.0;
    if(u_mode == 9){
        //boiling cells, dark spots with a bright rim, and slow rivers of hotter gas
        float cells = terrain(p * 19.0 + n * 2.2 + vec3(0.0, u_time * 0.10, u_time * 0.03));
        float river = terrain(spin(p, vec3(0.0, 1.0, 0.0), u_time * 0.013) * vec3(3.1, 5.6, 3.1) + cells * 0.55 + u_seed);
        float spot = dust(p * 3.4 + u_seed * 2.0) * 0.7 + dust(p * 9.0 + u_seed) * 0.3 + abs(p.y) * 0.16;
        float umbra = 1.0 - smoothstep(0.20, 0.27, spot);
        float rimlight = smoothstep(0.24, 0.30, spot) * (1.0 - smoothstep(0.30, 0.37, spot));
        float heat = smoothstep(0.20, 0.82, cells * 0.60 + river * 0.46 + grain * 0.16);
        heat = heat * (1.0 - umbra * 0.82) + rimlight * 0.22;
        float ribbon = 1.0 - smoothstep(0.0, 0.028, abs(river - 0.5 - 0.06 * sin(u_time * 0.21)));
        vec3 plasma = mix(u_mid * 0.30, mix(u_mid, vec3(1.0, 0.97, 0.90), 0.72), heat);
        plasma += mix(u_mid, vec3(1.0), 0.5) * ribbon * 0.42 * smoothstep(0.35, 0.7, cells);
        plasma *= 1.08 - 0.46 * rim * rim;
        gl_FragColor = vec4(plasma + u_mid * (0.10 + pow(rim, 4.0) * 0.55), 1.0);
        return;
    }
    float h = v_color.r + (n - 0.5) * 0.23 + grain * 0.035;
    float ridge = abs(v_color.g - 0.5 + (n - 0.5) * 0.30);
    float sun = dot(normalize(v_normal), u_lightdir);
    float daylight = dot(radial, u_lightdir);
    float glow = 0.0;
    vec3 base = palette(h + (n - 0.5) * 0.45);
    vec3 emission = vec3(0.0);
    vec3 toEye = normalize(u_eye - radial);
    float night = 1.0 - smoothstep(-0.16, 0.10, daylight);
    float shine = 0.0;
    if(u_mode == 1){
        vec3 center = normalize(vec3(cos(u_seed), feature * 1.6 - 1.04, sin(u_seed)));
        float vortex = length((p - center) * vec3(1.0, 2.2, 1.0));
        float shear = feature * feature * 0.21;
        float y = frequency * (p.y + shear * (n - 0.5) + 0.09 * exp(-vortex * vortex * 9.0) * sin(vortex * 26.0));
        //neighbouring bands blow in opposite directions and fray where they meet
        float jet = sin(p.y * 17.0 * frequency + u_seed);
        vec3 wind = spin(p, vec3(0.0, 1.0, 0.0), jet * 0.16 * sin(u_time * 0.017));
        float fray = dust(wind * vec3(5.0, 21.0, 5.0) + vec3(u_time * 0.03 * jet, 0.0, u_seed)) - 0.5;
        y += fray * 0.021 * (0.4 + abs(jet));
        float stripes = terrain(vec3(y * 15.0, wind.x * 0.74, wind.z * 0.74 + u_seed));
        base = palette(stripes + 0.105 * sin(y * 128.0) + 0.11 * sin(y * 38.0) + 0.2 * (n - 0.5));
        base = mix(base, u_low * 1.25, 0.65 * (1.0 - smoothstep(0.12, 0.24, vortex)));
        float arms = 0.5 + 0.5 * sin(vortex * 62.0 - atan(p.y - center.y, dot(p, cross(center, vec3(0.0, 1.0, 0.0)))) * 2.0 - u_time * 0.5);
        base = mix(base, u_high, arms * 0.55 * smoothstep(0.03, 0.10, vortex) * (1.0 - smoothstep(0.16, 0.27, vortex)));
        emission = vec3(0.55, 0.68, 1.0) * lightning(p, u_seed, u_time) * night * (0.25 + stripes * 1.5);
    }else if(u_mode == 2){
        float coast = u_style.z;
        float beach = smoothstep(coast - 0.008, coast + 0.006, h);
        vec3 sea = mix(u_low * 0.7, mix(vec3(0.08,0.71,0.78),u_mid,0.48), smoothstep(coast - 0.14, coast, h));
        vec3 land = mix(vec3(0.9,0.81,0.53), mix(u_mid, u_high, smoothstep(0.51,0.86,h)), smoothstep(coast, coast + 0.035, h));
        base = mix(sea, land, beach);
        base = mix(base, vec3(0.88,0.97,1.0), smoothstep(1.05 - 0.46 * feature,1.09 - 0.25 * feature,abs(p.y) + 0.18 * (n - 0.5)));
        //the sun on the water, broken up by the waves
        float waves = dust(p * 120.0 + vec3(u_time * 0.35, 0.0, u_time * 0.21)) - 0.5;
        shine = (1.0 - beach) * (0.95 + waves * 0.9);
        if(u_air.x == 0.0){
            float clouds = terrain(p * 4.5 + vec3(n * 1.25, p.y * 3.0, u_time * 0.007));
            float cover = 0.86 * smoothstep(0.43 + 0.18 * feature,0.73,clouds);
            base = mix(base, vec3(0.98), cover);
            shine *= 1.0 - cover;
        }
    }else if(u_mode == 3){
        float cracks = 1.0 - smoothstep(0.002,0.014 + feature * 0.044, ridge);
        //lava creeps along the cracks, brighter in slow waves
        float creep = dust(p * 21.0 + vec3(0.0, u_time * 0.10, u_time * 0.06));
        float pulse = 0.62 + 0.38 * sin(u_time * 0.8 + n * 17.0) * creep + creep * 0.35;
        glow = max(cracks * smoothstep(0.34,0.63,n), 1.0 - smoothstep(0.2,0.31,h - feature * 0.2)) * pulse;
        base = palette(0.22 + n * 0.36);
        for(int i = 0; i < 4; i++){
            float power = u_vents[i].w;
            vec3 off = p - u_vents[i].xyz;
            float d = length(off) + (n - 0.5) * 0.055;
            //cone, crater lake, and streams that reach further while it erupts
            float cone = 1.0 - smoothstep(0.05, 0.20, d);
            base = mix(base, u_low * (0.65 + n * 0.5), cone * 0.75);
            float lake = 1.0 - smoothstep(0.020, 0.040, d);
            float streams = smoothstep(0.60, 0.74, dust(normalize(off + 0.0001) * 4.6 + u_vents[i].xyz * 9.0 + d * 1.5));
            streams *= (1.0 - smoothstep(0.06, 0.13 + power * 0.13, d)) * smoothstep(0.015, 0.05, d);
            glow = max(glow, max(lake * (0.7 + power * 0.9), streams * (0.35 + power * 0.8) * (0.7 + creep * 0.6)));
            emission += vec3(1.0, 0.30, 0.06) * exp(-d * 13.0) * power * 0.35;
        }
        emission += vec3(1.0,0.23,0.018) * glow + vec3(0.4,0.53,0.15) * pow(glow, 4.0);
    }else if(u_mode == 4){
        base = palette(0.16 + feature * 0.28 + h * 0.81 - 0.48 * exp(-ridge * (22.0 + feature * 80.0)));
        //blue light inside the crevasses, glitter where the ice faces the sun
        emission = mix(u_mid, vec3(0.35, 0.75, 1.0), 0.35) * exp(-ridge * 60.0) * 0.16;
        shine = 0.30 + 1.4 * smoothstep(0.76, 0.96, dust(p * 190.0));
    }else if(u_mode == 5){
        base = palette(h + 0.09 * sin(145.0 * mix(p.y,p.x,feature) + n * 21.0) + 0.07 * sin(36.0 * h));
        //sand carried over the dunes by the wind
        float gusts = dust(vec3(p.x * 6.0, p.y * 34.0, p.z * 6.0) + vec3(u_time * 0.22, n * 4.0, u_time * 0.10));
        base = mix(base, u_high, 0.34 * smoothstep(0.58, 0.86, gusts));
    }else if(u_mode == 6){
        base = palette(h + 0.14 * cos(45.0 * ridge));
        emission = u_high * exp(-ridge * (125.0 - feature * 98.0)) * smoothstep(0.49 - feature * 0.3,0.75,n);
        //pulses of energy run through the veins and the crystals answer
        float beat = 0.5 + 0.5 * sin(u_time * 1.25 - v_color.r * 34.0 + n * 6.0);
        emission *= 0.45 + beat * beat * 1.15;
        shine = 0.22 + 1.9 * smoothstep(0.80, 0.97, dust(p * 130.0)) * (0.4 + 0.6 * sin(u_time * 2.0 + h * 90.0));
    }else if(u_mode == 8){
        float edge = daylight + (n - 0.5) * 0.36;
        base = mix(vec3(0.4,0.72,1.0), vec3(0.96,0.49,0.21), smoothstep(-0.15,0.15,edge)) * (0.4 + h);
        emission = vec3(1.0,0.23,0.025) * exp(-abs(edge) * 12.0) * (0.75 + 0.5 * dust(p * 12.0 + vec3(u_time * 0.12, 0.0, 0.0))) + base * 0.22;
    }else{
        base = palette(h + (n - 0.5) * 0.68 + 0.13 * cos(42.0 * h));
        if(u_mode == 7){
            //metal plates catch the light; the deepest seams still smoulder
            shine = 0.42 * smoothstep(0.45, 0.8, n);
            emission = vec3(1.0, 0.36, 0.08) * exp(-ridge * 120.0) * smoothstep(0.56, 0.74, n) * (0.35 + 0.25 * sin(u_time * 0.9 + n * 25.0));
        }
    }
    if(u_air.x > 0.0){
        vec3 over = spin(normalize(p + u_sunlocal * 0.028), vec3(0.0, 1.0, 0.0), -u_airspin);
        float shadow = smoothstep(u_cover.x, u_cover.x + u_cover.y * 1.2, cloudMass(cloudPoint(over, u_air, u_seed, u_time)));
        base *= 1.0 - 0.52 * shadow * u_cover.z;
        shine *= 1.0 - shadow;
    }
    float intensity = 0.14 + 0.91 * pow(max(0.0,sun),0.68) * smoothstep(-0.15,0.06,daylight);
    vec3 lit = base * intensity * (1.0 + grain * 0.23) + emission;
    if(u_mode != 0) lit += u_high * pow(rim, 3.0) * 0.36 * smoothstep(-0.3,0.4,daylight);
    if(shine > 0.0){
        float mirror = max(0.0, dot(normalize(mix(radial, normalize(v_normal), 0.35)), normalize(u_lightdir + toEye)));
        lit += mix(vec3(1.0, 0.93, 0.80), u_high, 0.25) * (pow(mirror, 70.0) * 0.42 + pow(mirror, 9.0) * 0.10) * shine * smoothstep(0.0, 0.2, daylight);
    }
    gl_FragColor = vec4(lit,1.0);
}
