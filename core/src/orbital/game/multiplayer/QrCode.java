package orbital.game.multiplayer;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Small local QR Code encoder (byte mode, ECC level L, versions 1-10) used for room links. No external service. */
public final class QrCode{
    private static final int[] ALIGNMENT = {0, 0, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 18, 22, 26, 30, 34, 22, 24, 26, 28, 30};
    private static final int[] ALIGN_SECOND = {0, 0, 0, 0, 0, 0, 0, 38, 42, 46, 50};

    //version tables for ECC level L: total codewords, data codewords, and number of RS blocks (1 or 2)
    private static final int[] TOTAL_CODEWORDS = {0, 26, 44, 70, 100, 134, 172, 196, 242, 292, 346};
    private static final int[] DATA_CODEWORDS = {0, 19, 34, 55, 80, 108, 136, 156, 194, 232, 274};
    private static final int[] BLOCKS = {0, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2};

    public final int size;
    public final int version;
    public final boolean[][] modules;

    private QrCode(int version, boolean[][] modules){
        this.version = version;
        this.size = version * 4 + 17;
        this.modules = modules;
    }

    public static QrCode encode(String text){
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = 1;
        for(; version <= 10; version++){
            int capacityBits = DATA_CODEWORDS[version] * 8;
            int countBits = version <= 9 ? 8 : 16;
            int needed = 4 + countBits + data.length * 8;
            if(needed <= capacityBits) break;
        }
        if(version > 10) throw new IllegalArgumentException("Text too long for QR");
        boolean[][] grid = new boolean[version * 4 + 17][version * 4 + 17];
        QrBuilder builder = new QrBuilder(grid, version);
        builder.drawFunctionPatterns();
        byte[] codewords = builder.buildCodewords(data, version);
        builder.drawCodewords(codewords);
        builder.drawFormatBits(0);
        builder.drawVersion();
        return new QrCode(version, grid);
    }

    private static final class QrBuilder{
        final boolean[][] modules;
        final boolean[][] function;
        final int size, version;

        QrBuilder(boolean[][] grid, int version){
            this.modules = grid;
            this.version = version;
            this.size = grid.length;
            this.function = new boolean[size][size];
        }

        boolean inBounds(int x, int y){ return x >= 0 && y >= 0 && x < size && y < size; }

        void setFunction(int x, int y, boolean dark){
            if(!inBounds(x, y)) return;
            modules[y][x] = dark;
            function[y][x] = true;
        }

        void drawFunctionPatterns(){
            for(int i = 0; i < size; i++){
                setFunction(6, i, i % 2 == 0);
                setFunction(i, 6, i % 2 == 0);
            }
            drawFinder(3, 3);
            drawFinder(size - 4, 3);
            drawFinder(3, size - 4);
            int[] centers = alignmentCenters(version);
            for(int i = 0; i < centers.length; i++){
                for(int j = 0; j < centers.length; j++){
                    boolean nearFinder = (i == 0 && j == 0) || (i == 0 && j == centers.length - 1) || (i == centers.length - 1 && j == 0);
                    if(!nearFinder) drawAlignment(centers[i], centers[j]);
                }
            }
            //Reserve both format copies and version information areas before data placement.
            for(int i = 0; i < 15; i++){
                int[] f = formatPosition(i);
                setFunction(f[0], f[1], false);
            }
            for(int i = 0; i < 8; i++) setFunction(size - 1 - i, 8, false);
            for(int i = 8; i < 15; i++) setFunction(8, size - 15 + i, false);
            //dark module
            setFunction(8, size - 8, true);
            if(version >= 7){
                for(int i = 0; i < 18; i++){
                    int a = size - 11 + i % 3, b = i / 3;
                    setFunction(a, b, false);
                    setFunction(b, a, false);
                }
            }
        }

        private static int[] alignmentCenters(int version){
            switch(version){
                case 2: return new int[]{6, 18};
                case 3: return new int[]{6, 22};
                case 4: return new int[]{6, 26};
                case 5: return new int[]{6, 30};
                case 6: return new int[]{6, 34};
                case 7: return new int[]{6, 22, 38};
                case 8: return new int[]{6, 24, 42};
                case 9: return new int[]{6, 26, 46};
                case 10: return new int[]{6, 28, 50};
                default: return new int[0];
            }
        }

        void drawFinder(int cx, int cy){
            for(int dy = -4; dy <= 4; dy++){
                for(int dx = -4; dx <= 4; dx++){
                    int dist = Math.max(Math.abs(dx), Math.abs(dy));
                    boolean dark = dist != 2 && dist != 4;
                    setFunction(cx + dx, cy + dy, dark);
                }
            }
        }

        void drawAlignment(int cx, int cy){
            for(int dy = -2; dy <= 2; dy++){
                for(int dx = -2; dx <= 2; dx++){
                    int dist = Math.max(Math.abs(dx), Math.abs(dy));
                    setFunction(cx + dx, cy + dy, dist != 1);
                }
            }
        }

        byte[] buildCodewords(byte[] data, int version){
            int capacityBits = DATA_CODEWORDS[version] * 8;
            BitBuffer bits = new BitBuffer();
            bits.append(4, 4); //byte mode
            bits.append(data.length, version <= 9 ? 8 : 16);
            for(byte b : data) bits.append(b & 0xff, 8);
            int terminator = Math.min(4, capacityBits - bits.length);
            bits.append(0, terminator);
            while(bits.length % 8 != 0) bits.append(0, 1);
            for(int pad = 0xEC; bits.length < capacityBits; pad ^= 0xEC ^ 0x11) bits.append(pad, 8);
            byte[] dataBytes = bits.toBytes();
            int blocks = BLOCKS[version];
            int eccLength = (TOTAL_CODEWORDS[version] - DATA_CODEWORDS[version]) / blocks;
            int dataPerBlock = DATA_CODEWORDS[version] / blocks;
            byte[][] datas = new byte[blocks][dataPerBlock];
            byte[][] eccs = new byte[blocks][eccLength];
            for(int b = 0; b < blocks; b++){
                System.arraycopy(dataBytes, b * dataPerBlock, datas[b], 0, dataPerBlock);
                byte[] ecc = reedSolomon(datas[b], eccLength);
                System.arraycopy(ecc, 0, eccs[b], 0, eccLength);
            }
            byte[] result = new byte[TOTAL_CODEWORDS[version]];
            int at = 0;
            for(int i = 0; i < dataPerBlock; i++){
                for(int b = 0; b < blocks; b++) result[at++] = datas[b][i];
            }
            for(int i = 0; i < eccLength; i++){
                for(int b = 0; b < blocks; b++) result[at++] = eccs[b][i];
            }
            return result;
        }

        void drawCodewords(byte[] codewords){
            int bitIndex = 0;
            for(int right = size - 1; right >= 1; right -= 2){
                if(right == 6) right = 5;
                for(int vert = 0; vert < size; vert++){
                    for(int j = 0; j < 2; j++){
                        int x = right - j;
                        boolean upward = ((right + 1) & 2) == 0;
                        int y = upward ? size - 1 - vert : vert;
                        if(!function[y][x]){
                            boolean dark = false;
                            if(bitIndex < codewords.length * 8){
                                dark = ((codewords[bitIndex >>> 3] >>> (7 - (bitIndex & 7))) & 1) != 0;
                            }
                            bitIndex++;
                            if(mask(x, y)) dark = !dark;
                            modules[y][x] = dark;
                        }
                    }
                }
            }
        }

        boolean mask(int x, int y){
            return ((x + y) & 1) == 0; //mask pattern 0
        }

        int[] formatPosition(int i){
            //returns {x, y} for bit i of the 15 format bits (second copy at i>=15 handled separately)
            int[][] first = {{8,0},{8,1},{8,2},{8,3},{8,4},{8,5},{8,7},{8,8},{7,8},{5,8},{4,8},{3,8},{2,8},{1,8},{0,8}};
            return first[i];
        }

        void drawFormatBits(int mask){
            int eccFormat = 1; //L
            int data = (eccFormat << 3) | mask;
            int rem = data;
            for(int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
            int bits = ((data << 10) | rem) ^ 0x5412;
            for(int i = 0; i <= 5; i++) setFunction(8, i, bit(bits, i));
            setFunction(8, 7, bit(bits, 6));
            setFunction(8, 8, bit(bits, 7));
            setFunction(7, 8, bit(bits, 8));
            for(int i = 9; i < 15; i++) setFunction(14 - i, 8, bit(bits, i));
            for(int i = 0; i < 8; i++) setFunction(size - 1 - i, 8, bit(bits, i));
            for(int i = 8; i < 15; i++) setFunction(8, size - 15 + i, bit(bits, i));
            setFunction(8, size - 8, true);
        }

        void drawVersion(){
            if(version < 7) return;
            int rem = version;
            for(int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
            int bits = (version << 12) | rem;
            for(int i = 0; i < 18; i++){
                boolean dark = bit(bits, i);
                int a = size - 11 + i % 3, b = i / 3;
                setFunction(a, b, dark);
                setFunction(b, a, dark);
            }
        }

        boolean bit(int value, int index){
            return ((value >>> index) & 1) != 0;
        }
    }

    private static final class BitBuffer{
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int length;
        int current, currentBits;

        void append(int value, int bits){
            for(int i = bits - 1; i >= 0; i--){
                appendBit(((value >>> i) & 1) != 0);
            }
        }

        void appendBit(boolean one){
            if(currentBits == 8){
                bytes.write(current);
                current = 0;
                currentBits = 0;
            }
            if(one) current |= 1 << (7 - currentBits);
            currentBits++;
            length++;
        }

        byte[] toBytes(){
            if(currentBits > 0) bytes.write(current);
            currentBits = 0;
            return bytes.toByteArray();
        }
    }

    //Reed-Solomon over GF(256), primitive polynomial 0x11D.
    private static byte[] reedSolomon(byte[] data, int degree){
        int[] generator = new int[degree];
        generator[degree - 1] = 1;
        int root = 1;
        for(int i = 0; i < degree; i++){
            for(int j = 0; j < degree; j++){
                generator[j] = gfMult(generator[j], root);
                if(j + 1 < degree) generator[j] ^= generator[j + 1];
            }
            root = gfMult(root, 2);
        }
        int[] remainder = new int[degree];
        for(byte b : data){
            int factor = (b & 0xff) ^ remainder[0];
            System.arraycopy(remainder, 1, remainder, 0, degree - 1);
            remainder[degree - 1] = 0;
            for(int j = 0; j < degree; j++){
                remainder[j] ^= gfMult(generator[j], factor);
            }
        }
        byte[] result = new byte[degree];
        for(int i = 0; i < degree; i++) result[i] = (byte)remainder[i];
        return result;
    }

    private static int gfMult(int x, int y){
        int z = 0;
        for(int i = 7; i >= 0; i--){
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xff;
    }
}
