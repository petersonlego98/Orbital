"""Run the packaged arm64 JNI entry point with emulated direct-buffer JNI calls.
Requires unicorn and pyelftools. Pass liborbital_neon.so as the only argument.
"""
import random
import struct
import sys

from elftools.elf.elffile import ELFFile
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM
from unicorn.arm64_const import (UC_ARM64_REG_X0, UC_ARM64_REG_X30, UC_ARM64_REG_SP,
                                 UC_ARM64_REG_S0)

cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
base, env, table, data, stop = 0x100000, 0x200000, 0x201000, 0x220000, 0x250000
cpu.mem_map(base, 0x200000)
with open(sys.argv[1], 'rb') as binary:
    elf = ELFFile(binary)
    for seg in elf.iter_segments():
        if seg['p_type'] == 'PT_LOAD':
            cpu.mem_write(base + seg['p_vaddr'], seg.data())
    symbol = elf.get_section_by_name('.dynsym').get_symbol_by_name(
        'Java_orbital_engine_simd_AndroidNeon_step')[0]
    entry = base + symbol['st_value']

cpu.mem_write(env, struct.pack('<Q', table))
# JNI slots 230 and 231 return the buffer address and capacity.
def mock(slot, value):
    location = table + slot * 16
    cpu.mem_write(table + slot * 8, struct.pack('<Q', location))
    cpu.mem_write(location, struct.pack('<IIQ', 0x58000040, 0xd65f03c0, value))

def f(value):
    return struct.unpack('<f', struct.pack('<f', value))[0]

def check(n, start, length, dt, zero):
    mock(230, data)
    mock(231, n * 20)
    rows = [f(random.uniform(-10, 10)) for _ in range(n * 5)]
    rows[2*n:3*n:3] = [f(1e-8)] * ((n+2)//3)
    fmt = '<%df' % (n * 5)
    cpu.mem_write(data, struct.pack(fmt, *rows))
    for i, value in enumerate([env, 0, data, n, start, length, zero]):
        cpu.reg_write(UC_ARM64_REG_X0 + i, value)
    cpu.reg_write(UC_ARM64_REG_S0, struct.unpack('<I', struct.pack('<f', dt))[0])
    cpu.reg_write(UC_ARM64_REG_X30, stop)
    cpu.reg_write(UC_ARM64_REG_SP, 0x2f0000)
    cpu.emu_start(entry, stop, count=1000000)
    valid = 0 <= start <= n and 0 <= length <= n-start
    assert cpu.reg_read(UC_ARM64_REG_X0) == int(valid)
    if valid:
        for i in range(start, start+length):
            scale = max(f(1 - f(rows[4*n+i]*dt)), 0.)
            for j in (i, i+n):
                v = rows[2*n+j]
                moved = f(rows[j] + f(v*dt))
                if zero and abs(f(rows[j]-moved)) <= f(1e-6):
                    v = 0.
                rows[j] = moved
                rows[j+2*n] = f(v*scale)
    assert cpu.mem_read(data, n*20) == struct.pack(fmt, *rows), (n,start,length,dt,zero)

random.seed(46)
cases = [(5,0,5),(1,0,1),(1025,0,1025),(263,3,257),(9,4,0),(8,5,4),(8,-1,3),(8,2,-1)]
for case in cases:
    for delta in [0., 0.125, 1., 2.5]:
        for mode in [0,1]:
            check(*case, delta, mode)
print('NEON: 64 cases passed')
