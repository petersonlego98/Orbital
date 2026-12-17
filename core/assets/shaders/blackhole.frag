//black hole seen through a sphere around it: every pixel follows a ray of light while gravity bends it
uniform samplerCube u_sky;
uniform vec3 u_eye;
uniform float u_bound;
uniform float u_time;
uniform float u_stars;
varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_color;
varying vec3 v_radial;

const float HORIZON = 0.385;
const float INNER = 1.12;
const float OUTER = 2.42;

float flow(float d, float angle, float age){
    //the closer, the faster: each band turns at its own orbital speed
    float turn = angle - age * 1.5 / (d * sqrt(d));
    vec3 q = vec3(cos(turn) * d * 2.1, sin(turn) * d * 2.1, d * 1.9);
    return dust(q) * 0.6 + dust(q * vec3(1.9, 1.9, 1.7)) * 0.4;
}

vec4 disk(vec3 hit, vec3 ray, vec3 axis){
    float d = length(hit);
    if(d < INNER || d > OUTER) return vec4(0.0);
    vec3 side = normalize(cross(axis, vec3(0.0, 0.0, 1.0)));
    float angle = atan(dot(hit, cross(axis, side)), dot(hit, side));
    //two copies that restart in turns, or the streaks would wind up forever
    float age = fract(u_time / 9.0);
    float later = fract(u_time / 9.0 + 0.5);
    float gas = mix(flow(d, angle, later * 9.0 + 40.0), flow(d, angle, age * 9.0), 1.0 - abs(1.0 - 2.0 * age));
    float t = (d - INNER) / (OUTER - INNER);
    float body = smoothstep(0.0, 0.07, t) * (1.0 - smoothstep(0.45, 1.0, t));
    float heat = pow(1.0 - t, 1.7);
    vec3 color = mix(vec3(0.95, 0.20, 0.03), vec3(1.0, 0.60, 0.22), smoothstep(0.0, 0.45, heat));
    color = mix(color, vec3(1.0, 0.94, 0.84), smoothstep(0.50, 1.05, heat) * 0.85);
    //the side that comes towards the viewer is brighter and bluer
    float toward = dot(cross(axis, hit) / d, -ray) * 0.52 / sqrt(d);
    float boost = pow(1.0 / (1.0 - toward), 2.5);
    color = mix(color, vec3(0.74, 0.86, 1.0), clamp(boost - 1.35, 0.0, 1.0) * 0.45);
    //seen from the side the streaks are thinner than a pixel: melt them together
    float streak = mix(0.55, smoothstep(0.22, 0.78, gas), smoothstep(0.04, 0.42, abs(dot(ray, axis))));
    float alpha = body * (0.22 + streak * 0.78);
    //bright gas keeps its streaks instead of turning into a white stain
    vec3 light = color * (0.22 + streak * 1.15) * (0.35 + heat * 1.1) * boost;
    return vec4((1.0 - exp(-light * 1.9)) * alpha, alpha * 0.92);
}

void main(){
    vec3 pos = normalize(v_radial) * u_bound;
    vec3 ray = normalize(pos - u_eye);
    vec3 axis = normalize(vec3(0.24, 1.0, 0.12));
    vec3 spinning = cross(pos, ray);
    float turning = dot(spinning, spinning);
    vec3 vel = ray;
    vec4 sum = vec4(0.0);
    float nearest = 10.0;
    float swallowed = 0.0;
    float pull = 1.5 * HORIZON * turning;
    vec3 bend = -pos * (pull / pow(u_bound, 5.0));

    for(int i = 0; i < 26; i++){
        float rr = dot(pos, pos);
        float r = sqrt(rr);
        nearest = min(nearest, r);
        if(r < HORIZON * 1.03){
            swallowed = 1.0;
            break;
        }
        if(i > 2 && r > u_bound * 1.01) break;
        float dt = clamp(r * 0.19, 0.07, 0.46);
        vec3 next = pos + (vel + bend * (dt * 0.5)) * dt;
        float far = dot(next, next);
        vec3 nextBend = -next * (pull / (far * far * sqrt(far)));
        vec3 nextVel = vel + (bend + nextBend) * (dt * 0.5);
        float from = dot(pos, axis);
        float to = dot(next, axis);
        if(from * to < 0.0){
            //along the curve, not along the chord, or each step would leave its own stripe on the disk
            float cut = from / (from - to) * dt;
            float climb = dot(vel, axis);
            float turn = dot(bend, axis) * 0.5;
            cut -= (from + (climb + turn * cut) * cut) / (climb + 2.0 * turn * cut);
            vec4 gas = disk(pos + (vel + bend * (cut * 0.5)) * cut, normalize(nextVel), axis);
            sum += gas * (1.0 - sum.a);
        }
        pos = next;
        vel = nextVel;
        bend = nextBend;
    }

    float miss = sqrt(turning);
    float edge = 1.0 - smoothstep(u_bound * 0.80, u_bound * 0.985, miss);
    if(swallowed < 0.5){
        float ring = exp(-abs(nearest - HORIZON * 1.5) * 34.0);
        sum.rgb += vec3(1.0, 0.74, 0.46) * ring * 0.75 * (1.0 - sum.a * 0.5);
        //stars behind, smeared around the hole; at the rim the light goes straight again
        vec3 sky = textureCube(u_sky, normalize(mix(ray, normalize(vel), edge))).rgb * u_stars;
        sum.rgb += sky * (1.0 - sum.a);
        if(u_stars < 0.5 && max(sum.a, ring) < 0.02) discard;
    }
    gl_FragColor = vec4(sum.rgb, 1.0);
}
