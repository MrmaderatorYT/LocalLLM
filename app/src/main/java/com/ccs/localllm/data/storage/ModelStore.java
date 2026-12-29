package com.ccs.localllm.data.storage;

import android.content.Context;

import com.ccs.localllm.model.GgufNaming;
import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.LocalFileNames;
import com.ccs.localllm.model.ModelFile;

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
        this(new File(context.getExternalFilesDir(null), MODELS_DIRECTORY));
    }

    public ModelStore(File root) {
        this.root = root;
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
            if (child.isFile() && isModel(child.getName())) {
                models.add(new InstalledModel(child, projectorFor(child.getName())));
            }
        }
        Collections.sort(models, Comparator.comparingLong(InstalledModel::installedAt).reversed());
        return models;
    }

    public InstalledModel installed(String fileName) {
        return new InstalledModel(fileFor(fileName), projectorFor(fileName));
    }

    /**
     * The projector downloaded for a model, or {@code null}. The two are matched by the
     * repository in their names: a projector works with every quantisation of its own model
     * and with nothing else.
     */
    public File projectorFor(String modelFileName) {
        File best = null;
        int bestRank = Integer.MAX_VALUE;
        for (File sibling : filesOfSameOrigin(modelFileName)) {
            int rank = GgufNaming.projectorRank(new ModelFile(sibling.getName(), 0));
            if (isProjector(sibling.getName()) && rank < bestRank) {
                best = sibling;
                bestRank = rank;
            }
        }
        return best;
    }

    /** Also removes the projector once no other model of the repository needs it. */
    public boolean delete(String fileName) {
        File partial = partialFor(fileName);
        if (partial.exists()) {
            partial.delete();
        }
        boolean deleted = fileFor(fileName).delete();
        List<File> siblings = filesOfSameOrigin(fileName);
        for (File sibling : siblings) {
            if (isModel(sibling.getName())) {
                return deleted;
            }
        }
        for (File sibling : siblings) {
            if (isProjector(sibling.getName())) {
                sibling.delete();
            }
        }
        return deleted;
    }

    private List<File> filesOfSameOrigin(String fileName) {
        List<File> siblings = new ArrayList<>();
        String origin = LocalFileNames.origin(fileName);
        File[] children = directory().listFiles();
        if (origin.isEmpty() || children == null) {
            return siblings;
        }
        for (File child : children) {
            if (child.isFile() && origin.equals(LocalFileNames.origin(child.getName()))) {
                siblings.add(child);
            }
        }
        return siblings;
    }

    private static boolean isModel(String fileName) {
        return LocalFileNames.isGguf(fileName) && !GgufNaming.isProjector(fileName);
    }

    private static boolean isProjector(String fileName) {
        return LocalFileNames.isGguf(fileName) && GgufNaming.isProjector(fileName);
    }

    public long availableSpaceBytes() {
        return directory().getUsableSpace();
    }
}
