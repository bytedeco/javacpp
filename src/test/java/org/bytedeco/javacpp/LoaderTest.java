/*
 * Copyright (C) 2026 Javid Khan
 *
 * Licensed either under the Apache License, Version 2.0, or (at your option)
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation (subject to the "Classpath" exception),
 * either version 2, or any later version (collectively, the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *     http://www.gnu.org/licenses/
 *     http://www.gnu.org/software/classpath/license.html
 *
 * or as provided in the LICENSE.txt file that accompanied this code.
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.bytedeco.javacpp;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Test cases for the resource extraction done by {@link Loader}.
 *
 * @author Javid Khan
 */
public class LoaderTest {

    /** Creates a JAR file containing the given entry names, directories ending with "/". */
    static File createJarFile(File directory, String name, String... entryNames) throws IOException {
        File jarFile = new File(directory, name);
        ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(jarFile));
        try {
            for (String entryName : entryNames) {
                zos.putNextEntry(new ZipEntry(entryName));
                if (!entryName.endsWith("/")) {
                    zos.write("payload".getBytes("UTF-8"));
                }
                zos.closeEntry();
            }
        } finally {
            zos.close();
        }
        return jarFile;
    }

    @Test public void testExtractResourceFromDirectory() throws Exception {
        System.out.println("extractResource from directory");
        File tempDir = Files.createTempDirectory("javacpp-loader").toFile();
        File jarFile = createJarFile(tempDir, "test.jar", "res/", "res/lib.txt", "res/sub/", "res/sub/deep.txt");
        File outputDir = new File(tempDir, "output");
        assertTrue(outputDir.mkdirs());

        URL url = new URL("jar:" + jarFile.toURI() + "!/res/");
        assertEquals(outputDir, Loader.extractResource(url, outputDir, null, null));
        assertTrue(new File(outputDir, "lib.txt").exists());
        assertTrue(new File(outputDir, "sub/deep.txt").exists());
    }

    @Test public void testExtractResourceOutsideDirectory() throws Exception {
        System.out.println("extractResource outside directory");
        File tempDir = Files.createTempDirectory("javacpp-loader").toFile();
        File jarFile = createJarFile(tempDir, "test.jar", "res/", "res/lib.txt", "res/../../escaped.txt");
        File outputDir = new File(tempDir, "nested/output");
        assertTrue(outputDir.mkdirs());

        URL url = new URL("jar:" + jarFile.toURI() + "!/res/");
        try {
            Loader.extractResource(url, outputDir, null, null);
            fail("IOException not thrown for JAR entry pointing outside of the output directory");
        } catch (IOException e) {
            // expected
        }
        assertFalse(new File(tempDir, "escaped.txt").exists());
    }

    @Test public void testCacheResourceOutsideCacheDir() throws Exception {
        System.out.println("cacheResource outside cacheDir");
        File tempDir = Files.createTempDirectory("javacpp-loader").toFile();
        File jarFile = createJarFile(tempDir, "test.jar", "lib/", "lib/good.txt", "lib/../../../escaped.txt");
        File cacheDir = new File(tempDir, "cache");
        assertTrue(cacheDir.mkdirs());

        File savedCacheDir = Loader.cacheDir;
        try {
            Loader.cacheDir = cacheDir;
            // ... cache a normal entry first so that the subdirectory of the JAR file exists ...
            File good = Loader.cacheResource(new URL("jar:" + jarFile.toURI() + "!/lib/good.txt"));
            assertTrue(good.exists());

            try {
                Loader.cacheResource(new URL("jar:" + jarFile.toURI() + "!/lib/../../../escaped.txt"));
                fail("IOException not thrown for JAR entry pointing outside of the cache directory");
            } catch (IOException e) {
                // expected
            }
            assertFalse(new File(tempDir, "escaped.txt").exists());
        } finally {
            Loader.cacheDir = savedCacheDir;
        }
    }
}
