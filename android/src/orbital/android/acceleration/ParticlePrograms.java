package orbital.android.acceleration;

import static android.opengl.GLES31.*;

final class ParticlePrograms{
    private ParticlePrograms(){}

    static int link(String vertex, String fragment){
        int program = glCreateProgram();
        if(program == 0) throw new IllegalStateException("Cannot allocate particle program");
        try{
            if(fragment == null){
                attach(program, GL_COMPUTE_SHADER, "#version 310 es\n" + vertex);
            }else{
                attach(program, GL_VERTEX_SHADER, vertex);
                attach(program, GL_FRAGMENT_SHADER, fragment);
            }
            glLinkProgram(program);
            int[] ok = new int[1];
            glGetProgramiv(program, GL_LINK_STATUS, ok, 0);
            if(ok[0] == 0) throw new IllegalStateException(glGetProgramInfoLog(program));
            return program;
        }catch(RuntimeException e){
            glDeleteProgram(program);
            throw e;
        }
    }

    private static void attach(int program, int type, String text){
        int shader = glCreateShader(type);
        try{
            glShaderSource(shader, text);
            glCompileShader(shader);
            int[] ok = new int[1];
            glGetShaderiv(shader, GL_COMPILE_STATUS, ok, 0);
            if(ok[0] == 0) throw new IllegalStateException(glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
        }finally{
            glDeleteShader(shader);
        }
    }
}
