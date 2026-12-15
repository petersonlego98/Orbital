attribute vec4 a_position;
attribute vec3 a_normal;
attribute vec2 a_texCoord0;

uniform mat4 u_proj;
uniform mat4 u_trans;

varying vec3 v_normal;
varying vec3 v_world;
varying vec2 v_texCoords;

void main(){
    vec4 world = u_trans * a_position;
    v_world = world.xyz;
    //models are only scaled uniformly, so the model matrix is also valid for normals
    v_normal = (u_trans * vec4(a_normal, 0.0)).xyz;
    v_texCoords = a_texCoord0;
    gl_Position = u_proj * world;
}
