attribute vec4 a_position;

uniform mat4 u_proj;
uniform mat4 u_trans;

varying float v_depth;

void main(){
    gl_Position = u_proj * u_trans * a_position;
    v_depth = gl_Position.z * 0.5 + 0.5;
}
