package org.bytedeco.javacpp;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

/**
 * Test cases for {@link Loader} that do not need the native library.
 */
public class LoaderTest {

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
        File tmpdir = Files.createTempDirectory("javacpp").toFile();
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
        File tmpdir = Files.createTempDirectory("javacpp").toFile();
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
