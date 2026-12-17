"""Offscreen OpenGL ES 3.1 verification on Windows using the Android SDK ANGLE distribution.
Run from the repository root. No device or emulator is needed.
"""
import ctypes as c, os, pathlib
dll=pathlib.Path(os.environ["LOCALAPPDATA"])/'Android/Sdk/emulator/lib64/gles_angle'
dll_path=os.add_dll_directory(str(dll))
os.environ['VK_ICD_FILENAMES']=str(dll/'vk_swiftshader_icd.json')
egl=c.WinDLL(str(dll/'libEGL.dll'))
gl=c.WinDLL(str(dll/'libGLESv2.dll'))
ptr=c.c_void_p
def ints(*nums):return (c.c_int*len(nums))(*nums)
def fun(lib,func,ret,*args):
    f=getattr(lib,func);f.restype=ret;f.argtypes=args
    return f
display=fun(egl,'eglGetPlatformDisplay',ptr,c.c_uint,ptr,ptr)(0x3202,None,(c.c_ssize_t*5)(0x3203,0x3450,0x3209,0x3487,0x3038))
assert fun(egl,'eglInitialize',c.c_int,ptr,ptr,ptr)(display,None,None),hex(egl.eglGetError())
config=ptr()
n=c.c_int()
assert fun(egl,'eglChooseConfig',c.c_int,ptr,ptr,ptr,c.c_int,ptr)(display,ints(0x3033,1,0x3040,64,0x3038),c.byref(config),1,c.byref(n)) and n.value
surf=fun(egl,'eglCreatePbufferSurface',ptr,ptr,ptr,ptr)(display,config,ints(0x3057,32,0x3056,32,0x3038))
ctx=fun(egl,'eglCreateContext',ptr,ptr,ptr,ptr,ptr)(display,config,None,ints(0x3098,3,0x30fb,1,0x3038))
assert fun(egl,'eglMakeCurrent',c.c_int,ptr,ptr,ptr,ptr)(display,surf,surf,ctx),hex(egl.eglGetError())
print(fun(gl,'glGetString',c.c_char_p,c.c_int)(0x1f02),gl.glGetString(0x1f01))
import math
def make_program(*stages):
    program=gl.glCreateProgram()
    for shaderType,file in stages:
        source=pathlib.Path('core/assets/acceleration/'+file).read_bytes()
        if file.endswith('.comp'):source=b'#version 310 es\n'+source
        shader=gl.glCreateShader(shaderType)
        gl.glShaderSource(shader,1,c.byref(c.c_char_p(source)),None)
        gl.glCompileShader(shader)
        status=c.c_int()
        gl.glGetShaderiv(shader,0x8b81,c.byref(status))
        log=c.create_string_buffer(4096)
        gl.glGetShaderInfoLog(shader,4096,None,log)
        assert status.value,log.value
        gl.glAttachShader(program,shader)
        gl.glDeleteShader(shader)
    gl.glLinkProgram(program)
    gl.glGetProgramiv(program,0x8b82,c.byref(status))
    gl.glGetProgramInfoLog(program,4096,None,log)
    assert status.value,log.value
    return program
render=make_program((0x8b31,'particles.vert'),(0x8b30,'particles.frag'))
program=make_program((0x91b9,'particles.comp'))
gl.glUseProgram(program)
buf=c.c_uint()
gl.glGenBuffers(1,c.byref(buf))
ssbo=0x90D2
gl.glBindBufferBase(ssbo,0,buf)
for count in [64,65,1400,8192]:
    row=[0,0,1,1,0,0,0,0,1,0.5,0.2,1,0.5,1,1,3,90,1,0,0]
    rows=(c.c_float*(20*(count+1)))(*row*(count+1))
    gl.glBufferData(ssbo,c.c_ssize_t(c.sizeof(rows)),rows,0x88E0)
    gl.glUniform1ui(gl.glGetUniformLocation(program,b'count'),count)
    gl.glDispatchCompute((count+63)//64,1,1)
    gl.glMemoryBarrier(0x201)
    addr=fun(gl,'glMapBufferRange',ptr,c.c_uint,c.c_ssize_t,c.c_ssize_t,c.c_uint)(ssbo,0,c.sizeof(rows),1)
    assert addr and gl.glGetError()==0
    results=type(rows).from_address(addr)
    for i in range(count):
        for value,expected in zip(results[i*20+8:i*20+16],[.75,.375,.15,.75,0,2.5,2.5,.75]):
            assert math.isclose(value,expected,abs_tol=.0001),(i,value,expected)
    assert results[count*20:]==rows[count*20:]
    gl.glUnmapBuffer(ssbo)
    print('GLES 3.1 compute OK',count)
gl.glDeleteProgram(program)
gl.glDeleteProgram(render)
fun(egl,'eglTerminate',c.c_int,ptr)(display)
