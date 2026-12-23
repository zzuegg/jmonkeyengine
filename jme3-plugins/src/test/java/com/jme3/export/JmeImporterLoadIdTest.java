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
package com.jme3.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryImporter;
import com.jme3.export.xml.XMLExporter;
import com.jme3.export.xml.XMLImporter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link JmeImporter#getLoadId()} with importers that load several files.
 */
class JmeImporterLoadIdTest {

    private static final List<Object> IDS = new ArrayList<>();
    private static boolean cancel;

    private interface Loader {
        Savable load(ByteArrayInputStream in) throws IOException;
    }

    /** Remembers the id that it sees. */
    public static class Probe implements Savable {
        private Probe child;

        public Probe() {
        }

        private Probe(Probe child) {
            this.child = child;
        }

        @Override
        public void write(JmeExporter ex) throws IOException {
            ex.getCapsule(this).write(child, "child", null);
        }

        @Override
        public void read(JmeImporter im) throws IOException {
            IDS.add(im.getLoadId());
            child = (Probe) im.getCapsule(this).readSavable("child", null);
            if (cancel && child == null) {
                throw new CancellationException();
            }
        }
    }

    @BeforeEach
    void setUp() {
        IDS.clear();
        cancel = false;
    }

    @Test
    void binary() throws IOException {
        BinaryImporter importer = new BinaryImporter();
        check(new BinaryExporter(), importer::load);
    }

    @Test
    void xml() throws IOException {
        XMLImporter importer = new XMLImporter();
        check(new XMLExporter(), importer::load);
    }

    private static void check(JmeExporter exporter, Loader loader) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.save(new Probe(new Probe(null)), out);
        byte[] file = out.toByteArray();

        loader.load(new ByteArrayInputStream(file));
        cancel = true;
        assertThrows(CancellationException.class, () -> loader.load(new ByteArrayInputStream(file)));
        cancel = false;
        loader.load(new ByteArrayInputStream(file));

        assertEquals(6, IDS.size());
        for (int i = 0; i < 6; i += 2) {
            assertSame(IDS.get(i), IDS.get(i + 1), "two objects of one file");
        }
        assertNotSame(IDS.get(0), IDS.get(2), "the cancelled file");
        assertNotSame(IDS.get(2), IDS.get(4), "the file after the cancelled one");
        assertNotSame(IDS.get(0), IDS.get(4));
    }
}
