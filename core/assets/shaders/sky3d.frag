//ringed gas giant, traced on a quad: the planet has radius 1 and the viewer looks along -Z
uniform sampler2D u_texture;
uniform vec3 u_sun;
uniform vec3 u_axis;
uniform float u_time;

varying vec2 v_uv;

float ring(float r){
    float body = smoothstep(1.32, 1.4, r) * (1.0 - smoothstep(2.2, 2.32, r));
    float grain = texture2D(u_texture, vec2(r * 0.9, 0.37)).b * 0.65 + texture2D(u_texture, vec2(r * 3.1, 0.81)).b * 0.35;
    float gap = smoothstep(0.012, 0.035, abs(r - 1.86));
    return body * gap * clamp(grain * 1.5 - 0.12, 0.0, 1.0);
}

void main(){
    vec2 p = v_uv;
    float rr = dot(p, p);
    vec4 result = vec4(0.0);
    float surface = -10.0;

    if(rr < 1.0){
        vec3 n = vec3(p, sqrt(1.0 - rr));
        surface = n.z;
        vec3 side = normalize(cross(u_axis, vec3(0.0, 0.0, 1.0)));
        float lat = dot(n, u_axis);
        float lon = atan(dot(n, side), dot(n, cross(side, u_axis))) / 6.2832 + u_time * 0.0015;
        float warp = texture2D(u_texture, vec2(lon * 3.0, lat * 1.4)).b - 0.5;
        float fine = texture2D(u_texture, vec2(lon * 2.0 + warp * 0.05, lat * 2.6 + warp * 0.09)).b;
        float band = texture2D(u_texture, vec2(0.21 + warp * 0.015, lat * 0.55 + warp * 0.035)).b;
        vec3 color = mix(vec3(0.13, 0.20, 0.40), vec3(0.45, 0.55, 0.72), smoothstep(0.25, 0.6, band));
        color = mix(color, vec3(0.86, 0.60, 0.44), smoothstep(0.55, 0.85, band) * 0.85);
        color *= 0.75 + fine * 0.5;

        float day = dot(n, u_sun);
        float light = smoothstep(-0.12, 0.75, day);
        float t = -dot(n, u_axis) / dot(u_sun, u_axis);
        if(t > 0.0) light *= 1.0 - ring(length(n + u_sun * t)) * 0.8;
        color *= light * 1.05 + 0.02;
        color += vec3(0.30, 0.52, 0.95) * pow(1.0 - n.z, 2.5) * (smoothstep(-0.3, 0.5, day) * 0.9);
        //feathers the last pixels of the limb
        result = vec4(color, 1.0) * smoothstep(1.0, 0.985, rr);
    }else{
        float halo = exp(-(sqrt(rr) - 1.0) * 16.0) * smoothstep(-0.35, 0.6, dot(p / sqrt(rr), u_sun.xy) + u_sun.z * 0.4);
        result = vec4(vec3(0.25, 0.45, 0.9) * halo * 0.65, 0.0);
    }

    vec3 plane = vec3(p, -dot(p, u_axis.xy) / u_axis.z);
    if(plane.z > surface || rr >= 1.0){
        float along = dot(plane, u_sun);
        float shade = along < 0.0 ? smoothstep(0.9, 1.06, dot(plane, plane) - along * along) : 1.0;
        float a = ring(length(plane)) * 0.85;
        vec3 color = mix(vec3(0.50, 0.46, 0.52), vec3(0.95, 0.80, 0.66), a) * (shade * 0.8 + 0.05);
        result = vec4(color * a, a) + result * (1.0 - a);
    }
    gl_FragColor = result;
}
