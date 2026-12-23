/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.ui.font.outline;

/**
 * Reads glyph shapes from the CFF table of OpenType fonts, where each glyph is
 * a small program (a Type 2 charstring) that draws cubic curves.
 */
final class CompactOutlines implements OutlineTable {

    private static final int OP_CHAR_STRINGS = 17;
    private static final int OP_PRIVATE = 18;
    private static final int OP_SUBRS = 19;
    private static final int OP_FD_ARRAY = 12 << 8 | 36;
    private static final int OP_FD_SELECT = 12 << 8 | 37;

    private final FontData data;
    private final Index charStrings;
    private final Index globalSubrs;
    /** The local subroutines of each font dictionary; there is one unless the font is CID-keyed. */
    private final Index[] localSubrs;
    private final int fdSelect;

    CompactOutlines(FontData data, int cff) {
        this.data = data;
        Index names = new Index(cff + data.u8(cff + 2));
        Index topDicts = new Index(names.end);
        Index strings = new Index(topDicts.end);
        globalSubrs = new Index(strings.end);

        int top = topDicts.start(0);
        int topEnd = topDicts.start(1);
        charStrings = new Index(cff + operand(top, topEnd, OP_CHAR_STRINGS, 0));
        int fontDicts = operand(top, topEnd, OP_FD_ARRAY, 0);
        if (fontDicts == 0) {
            fdSelect = 0;
            localSubrs = new Index[] {readLocalSubrs(cff, top, topEnd)};
        } else {
            fdSelect = cff + operand(top, topEnd, OP_FD_SELECT, 0);
            Index dicts = new Index(cff + fontDicts);
            localSubrs = new Index[dicts.count];
            for (int i = 0; i < localSubrs.length; i++) {
                localSubrs[i] = readLocalSubrs(cff, dicts.start(i), dicts.start(i + 1));
            }
        }
    }

    private Index readLocalSubrs(int cff, int dict, int dictEnd) {
        int size = operand(dict, dictEnd, OP_PRIVATE, 0);
        if (size == 0) {
            return null;
        }
        int start = cff + operand(dict, dictEnd, OP_PRIVATE, 1);
        int subrs = operand(start, start + size, OP_SUBRS, 0);
        return subrs == 0 ? null : new Index(start + subrs);
    }

    /** Finds an operator in a dictionary and returns one of its whole-number operands, or 0. */
    private int operand(int start, int end, int operator, int which) {
        int[] operands = new int[48];
        int count = 0;
        int at = start;
        while (at < end) {
            int b = data.u8(at++);
            if (b <= 21) {
                int found = b == 12 ? 12 << 8 | data.u8(at++) : b;
                if (found == operator) {
                    return which < count ? operands[which] : 0;
                }
                count = 0;
            } else if (b == 28) {
                operands[count++] = data.s16(at);
                at += 2;
            } else if (b == 29) {
                operands[count++] = data.tag(at);
                at += 4;
            } else if (b == 30) {
                // A decimal number, which no operand that matters here uses.
                while ((data.u8(at) & 0xf) != 0xf) {
                    at++;
                }
                at++;
                operands[count++] = 0;
            } else if (b >= 247 && b <= 250) {
                operands[count++] = (b - 247) * 256 + data.u8(at++) + 108;
            } else if (b >= 251 && b <= 254) {
                operands[count++] = -(b - 251) * 256 - data.u8(at++) - 108;
            } else if (b >= 32 && b <= 246) {
                operands[count++] = b - 139;
            }
        }
        return 0;
    }

    private Index localSubrsOf(int glyph) {
        if (fdSelect == 0) {
            return localSubrs[0];
        }
        if (data.u8(fdSelect) == 0) {
            return localSubrs[data.u8(fdSelect + 1 + glyph)];
        }
        int low = 0;
        int high = data.u16(fdSelect + 1) - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (data.u16(fdSelect + 3 + mid * 3) <= glyph) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        return localSubrs[data.u8(fdSelect + 5 + low * 3)];
    }

    @Override
    public GlyphOutline read(int glyph, int leftSideBearing) {
        GlyphOutline outline = new GlyphOutline();
        if (glyph >= 0 && glyph < charStrings.count) {
            Program program = new Program(outline, localSubrsOf(glyph));
            program.run(charStrings.start(glyph), charStrings.start(glyph + 1), 0);
            outline.close();
        }
        return outline;
    }

    /** A list of byte ranges. */
    private final class Index {

        private final int count;
        private final int offsets;
        private final int offsetSize;
        private final int end;

        Index(int at) {
            count = data.u16(at);
            offsets = at + 3;
            offsetSize = count == 0 ? 0 : data.u8(at + 2);
            end = count == 0 ? at + 2 : start(count);
        }

        int start(int item) {
            if (item < 0 || item > count) {
                throw new IndexOutOfBoundsException("Item " + item + " of " + count);
            }
            int offset = 0;
            for (int i = 0; i < offsetSize; i++) {
                offset = offset << 8 | data.u8(offsets + item * offsetSize + i);
            }
            return offsets + (count + 1) * offsetSize - 1 + offset;
        }

        /** Returns the item that a subroutine number stands for. */
        int subroutine(double number) {
            return (int) number + (count < 1240 ? 107 : count < 33900 ? 1131 : 32768);
        }
    }

    /** Runs a charstring. */
    private final class Program {

        private static final int MAX_DEPTH = 10;
        /** Stops damaged programs, whose subroutines could call each other endlessly. */
        private static final int MAX_STEPS = 1 << 20;

        private final GlyphOutline outline;
        private final Index local;
        private final double[] stack = new double[513];
        private int size;
        private int hints;
        private int steps;
        private double x;
        private double y;

        Program(GlyphOutline outline, Index local) {
            this.outline = outline;
            this.local = local;
        }

        /** Returns false when the glyph is complete. */
        boolean run(int start, int end, int depth) {
            int at = start;
            while (at < end) {
                if (++steps > MAX_STEPS) {
                    throw new IndexOutOfBoundsException("The glyph program does not end");
                }
                int b = data.u8(at++);
                if (b == 28) {
                    stack[size++] = data.s16(at);
                    at += 2;
                } else if (b == 255) {
                    stack[size++] = data.tag(at) / 65536.0;
                    at += 4;
                } else if (b >= 251) {
                    stack[size++] = -(b - 251) * 256 - data.u8(at++) - 108;
                } else if (b >= 247) {
                    stack[size++] = (b - 247) * 256 + data.u8(at++) + 108;
                } else if (b >= 32) {
                    stack[size++] = b - 139;
                } else if (b == 10 || b == 29) {
                    Index subrs = b == 10 ? local : globalSubrs;
                    if (subrs == null || depth == MAX_DEPTH) {
                        throw new IndexOutOfBoundsException("Bad subroutine call");
                    }
                    int item = subrs.subroutine(stack[--size]);
                    if (!run(subrs.start(item), subrs.start(item + 1), depth + 1)) {
                        return false;
                    }
                } else if (b == 11) {
                    return true;
                } else if (b == 14) {
                    return false;
                } else if (b == 19 || b == 20) {
                    hints += size / 2;
                    size = 0;
                    at += (hints + 7) / 8;
                } else {
                    execute(b == 12 ? 12 << 8 | data.u8(at++) : b);
                    size = 0;
                }
            }
            return true;
        }

        private void execute(int operator) {
            switch (operator) {
                case 1: // hstem
                case 3: // vstem
                case 18: // hstemhm
                case 23: // vstemhm
                    hints += size / 2;
                    break;
                case 21: // rmoveto; an extra value below the arguments is the width
                    move(stack[size - 2], stack[size - 1]);
                    break;
                case 22: // hmoveto
                    move(stack[size - 1], 0);
                    break;
                case 4: // vmoveto
                    move(0, stack[size - 1]);
                    break;
                case 5: // rlineto
                    lines(0, size);
                    break;
                case 6: // hlineto
                case 7: // vlineto
                    for (int i = 0; i < size; i++) {
                        boolean horizontal = (operator == 6) == (i % 2 == 0);
                        line(horizontal ? stack[i] : 0, horizontal ? 0 : stack[i]);
                    }
                    break;
                case 8: // rrcurveto
                    curves(0, size);
                    break;
                case 24: // rcurveline
                    curves(0, size - 2);
                    lines(size - 2, size);
                    break;
                case 25: // rlinecurve
                    lines(0, size - 6);
                    curves(size - 6, size);
                    break;
                case 26: // vvcurveto
                    for (int i = size % 4; i + 4 <= size; i += 4) {
                        curve(i == 1 ? stack[0] : 0, stack[i], stack[i + 1], stack[i + 2], 0, stack[i + 3]);
                    }
                    break;
                case 27: // hhcurveto
                    for (int i = size % 4; i + 4 <= size; i += 4) {
                        curve(stack[i], i == 1 ? stack[0] : 0, stack[i + 1], stack[i + 2], stack[i + 3], 0);
                    }
                    break;
                case 30: // vhcurveto
                    alternatingCurves(false);
                    break;
                case 31: // hvcurveto
                    alternatingCurves(true);
                    break;
                default:
                    if (operator >> 8 == 12) {
                        flex(operator & 0xff);
                    }
                    break;
            }
        }

        private void move(double dx, double dy) {
            x += dx;
            y += dy;
            outline.moveTo(x, y);
        }

        private void line(double dx, double dy) {
            x += dx;
            y += dy;
            outline.lineTo(x, y);
        }

        private void curve(double dx1, double dy1, double dx2, double dy2, double dx3, double dy3) {
            double x1 = x + dx1;
            double y1 = y + dy1;
            double x2 = x1 + dx2;
            double y2 = y1 + dy2;
            x = x2 + dx3;
            y = y2 + dy3;
            outline.cubicTo(x1, y1, x2, y2, x, y);
        }

        private void lines(int from, int to) {
            for (int i = from; i + 2 <= to; i += 2) {
                line(stack[i], stack[i + 1]);
            }
        }

        private void curves(int from, int to) {
            for (int i = from; i + 6 <= to; i += 6) {
                curve(stack[i], stack[i + 1], stack[i + 2], stack[i + 3], stack[i + 4], stack[i + 5]);
            }
        }

        /** Curves that start and end along the axes, in turn. */
        private void alternatingCurves(boolean startHorizontal) {
            boolean horizontal = startHorizontal;
            for (int i = 0; i + 4 <= size; i += 4) {
                double last = size - i == 5 ? stack[i + 4] : 0;
                if (horizontal) {
                    curve(stack[i], 0, stack[i + 1], stack[i + 2], last, stack[i + 3]);
                } else {
                    curve(0, stack[i], stack[i + 1], stack[i + 2], stack[i + 3], last);
                }
                horizontal = !horizontal;
            }
        }

        /** Two curves that form a shallow bend. */
        private void flex(int operator) {
            double[] s = stack;
            if (operator == 34) { // hflex
                curve(s[0], 0, s[1], s[2], s[3], 0);
                curve(s[4], 0, s[5], -s[2], s[6], 0);
            } else if (operator == 35) { // flex
                curves(0, 12);
            } else if (operator == 36) { // hflex1
                curve(s[0], s[1], s[2], s[3], s[4], 0);
                curve(s[5], 0, s[6], s[7], s[8], -(s[1] + s[3] + s[7]));
            } else if (operator == 37) { // flex1
                double dx = s[0] + s[2] + s[4] + s[6] + s[8];
                double dy = s[1] + s[3] + s[5] + s[7] + s[9];
                boolean horizontal = Math.abs(dx) > Math.abs(dy);
                curve(s[0], s[1], s[2], s[3], s[4], s[5]);
                curve(s[6], s[7], s[8], s[9], horizontal ? s[10] : -dx, horizontal ? -dy : s[10]);
            }
        }
    }
}
