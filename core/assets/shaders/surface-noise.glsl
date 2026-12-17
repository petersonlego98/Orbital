#define HIGHP
float hash(vec3 p){
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float dust(vec3 p){
    vec3 grid = floor(p);
    vec3 f = fract(p);
    f = f*f*(3.0 - 2.0*f);
    vec3 dx = vec3(1.0, 0.0, 0.0);
    vec3 dy = dx.zxy;
    vec3 dz = dx.yzx;
    float a = mix(mix(hash(grid), hash(grid+dx), f.x), mix(hash(grid+dy), hash(grid+dx+dy), f.x), f.y);
    grid += dz;
    float b = mix(mix(hash(grid), hash(grid+dx), f.x), mix(hash(grid+dy), hash(grid+dx+dy), f.x), f.y);
    return mix(a,b,f.z);
}

vec3 spin(vec3 p, vec3 axis, float angle){
    float c = cos(angle);
    return p * c + cross(axis, p) * sin(angle) + axis * dot(axis, p) * (1.0 - c);
}

// Where to read the clouds above a point: three cyclones wind them up, then the wind smears them.
// air: frequency, stretch along the parallels, strength of the cyclones, unused
vec3 cloudPoint(vec3 p, vec4 air, float seed, float time){
    for(int i = 0; i < 3; i++){
        float k = float(i);
        float lon = seed * 3.0 + k * 2.3;
        vec3 eye = normalize(vec3(cos(lon), 0.62 * sin(seed + k * 1.9), sin(lon)));
        vec3 away = p - eye;
        p = spin(p, eye, air.z * exp(-dot(away, away) * 13.0) * (k == 1.0 ? -1.0 : 1.0));
    }
    vec3 q = p * vec3(1.0, air.y, 1.0) * air.x + vec3(seed, time * 0.012, seed * 0.7);
    return q + (dust(q * 0.8) - 0.5) * 1.3;
}

float cloudMass(vec3 q){
    return dust(q) * 0.62 + dust(q * 2.13) * 0.38;
}

// Sum of three strikes, each at a new place every couple of seconds.
float lightning(vec3 p, float seed, float time){
    float sum = 0.0;
    for(int i = 0; i < 3; i++){
        float k = float(i);
        float t = time * (0.5 + 0.19 * k) + k * 0.37 + seed;
        float turn = floor(t);
        float age = t - turn;
        vec3 at = vec3(hash(vec3(turn, k, 3.0)), hash(vec3(turn, k, 11.0)), hash(vec3(turn, k, 23.0))) - 0.5;
        vec3 away = p - normalize(at + 0.001);
        sum += exp(-dot(away, away) * 55.0) * exp(-age * 8.0) * step(0.3, hash(vec3(turn, floor(age * 26.0), k)));
    }
    return sum;
}
