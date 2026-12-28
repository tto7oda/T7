/*
 * T7 public storage directory helpers.
 * Migrates legacy ExteraGram folders without overwriting existing user files.
 */
package org.telegram.messenger;

import android.os.Environment;

import java.io.File;

public final class T7StorageDirectories {

    private T7StorageDirectories() {
    }

    public static File getMediaRootDirectory() {
        File externalRoot = Environment.getExternalStorageDirectory();
        File root = new File(externalRoot, "T7Gram");
        migrateDirectory(new File(externalRoot, "exteraGram"), root);
        root.mkdirs();
        renameLegacyChild(root, "exteraGram Images", "T7Gram Images");
        renameLegacyChild(root, "exteraGram Video", "T7Gram Video");
        return root;
    }

    public static File getPicturesDirectory() {
        File pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
        File directory = new File(pictures, "T7Gram");
        migrateDirectory(new File(pictures, "exteraGram"), directory);
        directory.mkdirs();
        return directory;
    }

    private static void renameLegacyChild(File parent, String oldName, String newName) {
        migrateDirectory(new File(parent, oldName), new File(parent, newName));
    }

    private static void migrateDirectory(File source, File destination) {
        if (source == null || destination == null || !source.exists() || source.equals(destination)) {
            return;
        }
        if (!destination.exists() && source.renameTo(destination)) {
            return;
        }
        if (!source.isDirectory() || !destination.isDirectory()) {
            return;
        }
        File[] children = source.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            File target = new File(destination, child.getName());
            if (!target.exists()) {
                child.renameTo(target);
            } else if (child.isDirectory() && target.isDirectory()) {
                migrateDirectory(child, target);
            }
        }
        File[] remaining = source.listFiles();
        if (remaining != null && remaining.length == 0) {
            source.delete();
        }
    }
}
