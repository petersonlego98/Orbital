#version 300 es
precision highp float;
layout(location=0) in vec4 centerCell;
layout(location=1) in vec4 velocityStretch;
layout(location=2) in vec4 tint;
layout(location=3) in vec4 shape;
uniform mat4 projection;
uniform vec3 rightAxis, upAxis, eye;
out vec2 uv;
out vec4 color;
void main(){
    vec2 corner = vec2((gl_VertexID & 1) == 0 ? -1.0 : 1.0, gl_VertexID < 2 ? -1.0 : 1.0);
    vec3 pos = centerCell.xyz;
    color = tint;
    if(velocityStretch.w > 0.0){
        vec3 dir = velocityStretch.xyz * velocityStretch.w;
        vec3 side = cross(dir, eye - (pos-dir));
        if(dot(side,side) < 0.000001){
            gl_Position = vec4(2.0,2.0,2.0,1.0);
            uv = vec2(0.0);
            return;
        }
        if(corner.x < 0.0){
            pos -= dir;
            color = vec4(0.0);
        }
        color.a = 0.0;
        pos += normalize(side) * (shape.z * corner.y);
        uv = vec2(0.25, 0.25 + corner.y * 0.24);
    }else{
        if(shape.w <= 0.003 || shape.z <= 0.0){
            gl_Position = vec4(2.0,2.0,2.0,1.0);
            uv = vec2(0.0);
            return;
        }
        pos += rightAxis * (corner.x * shape.x - corner.y * shape.y)
             + upAxis * (corner.x * shape.y + corner.y * shape.x);
        uv = vec2(mod(centerCell.w,2.0), floor(centerCell.w*0.5))*0.5 + 0.25 + corner*0.246;
    }
    gl_Position = projection * vec4(pos,1.0);
}
