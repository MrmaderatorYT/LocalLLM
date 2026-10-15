package com.ccs.localllm.data.storage;

import android.content.Context;

import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.LocalFileNames;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Owns the directory where downloaded GGUF weights live. */
public final class ModelStore {

    private static final String MODELS_DIRECTORY = "models";
    private static final String PARTIAL_SUFFIX = ".part";

    private final File root;

    public ModelStore(Context context) {
        this.root = new File(context.getExternalFilesDir(null), MODELS_DIRECTORY);
    }

    public File directory() {
        if (!root.exists()) {
            root.mkdirs();
        }
        return root;
    }

    public File fileFor(String fileName) {
        return new File(directory(), fileName);
    }

    /** Destination used while bytes are still arriving, so partial files never look installed. */
    public File partialFor(String fileName) {
        return new File(directory(), fileName + PARTIAL_SUFFIX);
    }

    public boolean contains(String fileName) {
        return fileFor(fileName).isFile();
    }

    /** Most recently installed first. */
    public List<InstalledModel> installed() {
        File[] children = directory().listFiles();
        List<InstalledModel> models = new ArrayList<>();
        if (children == null) {
            return models;
        }
        for (File child : children) {
            if (child.isFile() && LocalFileNames.isGguf(child.getName())) {
                models.add(new InstalledModel(child));
            }
        }
        Collections.sort(models, Comparator.comparingLong(InstalledModel::installedAt).reversed());
        return models;
    }

    public boolean delete(String fileName) {
        File partial = partialFor(fileName);
        if (partial.exists()) {
            partial.delete();
        }
        return fileFor(fileName).delete();
    }

    public long availableSpaceBytes() {
        return directory().getUsableSpace();
    }
}
