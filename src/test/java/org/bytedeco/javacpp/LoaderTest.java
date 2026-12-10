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
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/**
 * Test cases for the resource extraction and the cache directory of {@link Loader}.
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

    /** The permissions that must not be given to a directory inside {@code java.io.tmpdir}. */
    static final Set<PosixFilePermission> OTHER_USERS =
            EnumSet.range(PosixFilePermission.GROUP_READ, PosixFilePermission.OTHERS_EXECUTE);

    /** Returns whether the filesystem of the given directory keeps POSIX permissions. */
    static boolean hasPosixPermissions(File directory) {
        return Files.getFileAttributeView(directory.toPath(), PosixFileAttributeView.class) != null;
    }

    /** Calls {@link Loader#getCacheDir()} with the given directory as {@code java.io.tmpdir} and with
     *  the other candidates ruled out, so that the fallback inside it is the only one left. */
    static File getCacheDirIn(File tmpdir) throws IOException {
        File cacheDir = Loader.cacheDir;
        String cachedir = System.getProperty("org.bytedeco.javacpp.cachedir");
        String cacheDirName = System.getProperty("org.bytedeco.javacpp.cacheDir");
        String userHome = System.getProperty("user.home");
        String ioTmpdir = System.getProperty("java.io.tmpdir");
        File home = new File(tmpdir, "home");
        assertTrue(home.createNewFile());
        try {
            Loader.cacheDir = null;
            System.clearProperty("org.bytedeco.javacpp.cachedir");
            System.clearProperty("org.bytedeco.javacpp.cacheDir");
            // a file, not a directory, so that ~/.javacpp/cache/ cannot be created
            System.setProperty("user.home", home.getAbsolutePath());
            System.setProperty("java.io.tmpdir", tmpdir.getAbsolutePath());
            return Loader.getCacheDir();
        } finally {
            Loader.cacheDir = cacheDir;
            System.setProperty("java.io.tmpdir", ioTmpdir);
            System.setProperty("user.home", userHome);
            if (cachedir != null) {
                System.setProperty("org.bytedeco.javacpp.cachedir", cachedir);
            }
            if (cacheDirName != null) {
                System.setProperty("org.bytedeco.javacpp.cacheDir", cacheDirName);
            }
        }
    }

    @Test public void testCacheDirInTempDir() throws Exception {
        System.out.println("CacheDirInTempDir");
        File tmpdir = Files.createTempDirectory("javacpp-loader").toFile();
        try {
            File cacheDir = getCacheDirIn(tmpdir);
            File dir = cacheDir.getParentFile();
            assertEquals("cache", cacheDir.getName());
            assertEquals(".javacpp-" + System.getProperty("user.name"), dir.getName());
            assertEquals(Loader.getCanonicalFile(tmpdir), dir.getParentFile());
            if (hasPosixPermissions(dir)) {
                Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(dir.toPath());
                for (PosixFilePermission permission : OTHER_USERS) {
                    assertFalse(dir + " has " + permission, permissions.contains(permission));
                }
            }
        } finally {
            Loader.deleteDirectory(tmpdir);
        }
    }

    @Test public void testCacheDirWritableByOtherUsers() throws Exception {
        System.out.println("CacheDirWritableByOtherUsers");
        File tmpdir = Files.createTempDirectory("javacpp-loader").toFile();
        assumeTrue(hasPosixPermissions(tmpdir));
        try {
            // stands in for a directory that another user of the machine got there first
            File dir = new File(tmpdir, ".javacpp-" + System.getProperty("user.name"));
            assertTrue(dir.mkdir());
            Files.setPosixFilePermissions(dir.toPath(), PosixFilePermissions.fromString("rwxrwxrwx"));
            try {
                fail("Extracted to " + getCacheDirIn(tmpdir));
            } catch (IOException e) {
                // expected: nothing should get extracted where other users can replace it
            }
        } finally {
            Loader.deleteDirectory(tmpdir);
        }
    }
}
