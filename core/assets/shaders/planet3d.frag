//forest planet seen from orbit, traced on a quad: radius 1, the viewer looks along -Z
uniform sampler2D u_texture;
uniform vec3 u_sun;
uniform float u_time;

varying vec2 v_uv;

float field(vec3 p, float scale){
    vec3 w = abs(p);
    w = w * w * w;
    w /= w.x + w.y + w.z;
    p *= scale;
    return texture2D(u_texture, p.yz).b * w.x + texture2D(u_texture, p.xz).b * w.y + texture2D(u_texture, p.xy).b * w.z;
}

vec3 spin(vec3 p, float angle){
    float c = cos(angle), s = sin(angle);
    return vec3(p.x * c + p.z * s, p.y, p.z * c - p.x * s);
}

void main(){
    float rr = dot(v_uv, v_uv);
    float r = sqrt(rr);
    vec4 result;

    if(rr < 1.0){
        vec3 n = vec3(v_uv, sqrt(1.0 - rr));
        vec3 p = spin(n, u_time * 0.02 + 2.0);
        float land = field(p, 0.34) * 0.62 + field(p, 0.9) * 0.28 + field(p, 2.4) * 0.10;
        float fine = field(p, 4.5);
        float shore = smoothstep(0.43, 0.47, land);
        vec3 forest = mix(vec3(0.10, 0.27, 0.13), vec3(0.27, 0.50, 0.22), smoothstep(0.46, 0.66, land)) * (0.6 + fine * 0.8);
        vec3 water = vec3(0.05, 0.20, 0.36);
        vec3 ground = mix(water, forest, shore);

        vec3 q = spin(n, u_time * 0.035 + 0.6);
        float cover = field(q + vec3(0.0, 0.3, 0.0), 0.45) * 0.6 + field(q, 1.5) * 0.4;
        float cloud = smoothstep(0.50, 0.68, cover);
        float shadow = smoothstep(0.50, 0.68, field(q + u_sun * 0.03 + vec3(0.0, 0.3, 0.0), 0.45) * 0.6 + field(q + u_sun * 0.03, 1.5) * 0.4);

        float day = dot(n, u_sun);
        float light = smoothstep(-0.15, 0.7, day);
        vec3 color = ground * (1.0 - shadow * 0.45);
        color += vec3(1.0, 0.9, 0.7) * pow(max(dot(reflect(-u_sun, n), vec3(0.0, 0.0, 1.0)), 0.0), 24.0) * (1.0 - shore) * 0.6;
        color = mix(color, vec3(0.88, 0.93, 0.98), cloud * 0.85);
        color *= light * 1.1 + 0.025;
        //air: thin in the middle, thick on the limb, warm on the terminator
        float limb = pow(1.0 - n.z, 2.2);
        color = mix(color, vec3(0.42, 0.72, 0.95) * light, limb * 0.75);
        color += vec3(0.5, 0.22, 0.08) * exp(-day * day * 40.0) * 0.28;
        result = vec4(color, 1.0) * smoothstep(1.0, 0.99, r);
    }else{
        result = vec4(0.0);
    }
    float halo = exp(-max(r - 0.99, 0.0) * 22.0) * step(0.985, r) * smoothstep(-0.4, 0.7, dot(v_uv / r, u_sun.xy) + u_sun.z * 0.4);
    result.rgb += vec3(0.35, 0.66, 0.95) * halo * 0.75;
    gl_FragColor = result;
}
