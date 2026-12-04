package minerva.publish;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.pmw.tinylog.Logger;

import com.google.gson.Gson;

import github.soltaufintel.amalia.base.FileService;
import minerva.MinervaWebapp;
import minerva.model.AttachmentsSO;
import minerva.model.BookSO;
import minerva.model.SeiteSO;
import minerva.model.SeitenSO;
import minerva.model.UserSO;
import minerva.model.WorkspaceSO;
import minerva.seite.ViewSeitePage;
import minerva.user.User;
import ohhtml.toc.HelpKeysForHeading;
import ohhtml.toc.TocEntry;

// TODO duplicate class name (Export books... vs. Jenkins/Azure)
public class PublishService {
    private final List<String> langs;
    
    public PublishService(String langsStr) {
        langs = new ArrayList<>();
        for (String lang : langsStr.split(",")) {
            langs.add(lang);
        }
        if (langs.isEmpty()) {
            throw new RuntimeException("Parameter lang must not be empty!");
        }
    }

    public File loginAndPublish(String login, String password, String branch) {
        UserSO userSO = new UserSO((User) MinervaWebapp.factory().getBackendService().login(login, password, null));
        WorkspaceSO workspace = userSO.getWorkspace(branch);
        return publish(workspace);
    }

    private File publish(WorkspaceSO workspace) {
        File targetFolder = MinervaWebapp.factory().getWorkFolder("publish");
        FileService.deleteDirectory(targetFolder);
        targetFolder.mkdirs();
        String login = workspace.getUser().getLogin();
        String prefix = login + " | " + workspace.getBranch() + " | ";
        Logger.debug(prefix + "Publishing to " + targetFolder.getAbsolutePath() + " ...");
        // root level
        TocEntry root = newTocEntry();
        root.setTitle("root");
        root.setId("root");
        // language level
        Map<String, TocEntry> langRoot = new HashMap<>();
        for (String lang : langs) {
            TocEntry langRootPage = newTocEntry();
            langRootPage.setTitle(lang);
            langRootPage.setId(lang);
            root.getSubpages().add(langRootPage);
            langRoot.put(lang, langRootPage);
        }
        // book level
        for (BookSO book : workspace.getBooks()) {
            if (book.getBook().getType().isPublic()) {
                Map<String, TocEntry> bookPages = new HashMap<>();
                for (String lang : langs) {
                    TocEntry bookPage = newTocEntry();
                    bookPage.setId(book.getBook().getFolder());
                    bookPage.setTitle(book.getBook().getTitle().getString(lang));
                    langRoot.get(lang).getSubpages().add(bookPage);
                    bookPages.put(lang, bookPage);
                }
                // page level
                copyHtmlAndImg(book.getSeiten(), bookPages, targetFolder, workspace.getBranch());
            }
        }
        // save table of contents file
        File tocJson = new File(targetFolder, "toc.json");
        FileService.savePlainTextFile(tocJson, new Gson().toJson(root)); // no pretty print
        Logger.debug(prefix + "saved to " + tocJson.getAbsolutePath());
        // save exclusions file
        File exclusionsFile = new File(targetFolder, "exclusions.txt");
        FileService.savePlainTextFile(exclusionsFile, workspace.getExclusions().get());
        Logger.debug(prefix + "saved to " + exclusionsFile.getAbsolutePath());
        return targetFolder;
    }
    
    private void copyHtmlAndImg(SeitenSO seiten, Map<String, TocEntry> parent, File targetFolder, String branch) {
        if (seiten.isEmpty()) {
            return;
        }
        File sourceImgFolder = new File(seiten.get(0).getBook().getFolder(), "img");
        File targetImgFolder = new File(targetFolder, "img");
        Map<String, TocEntry> pages = new HashMap<>();
        for (SeiteSO seite : seiten) {
            boolean copied = false;
            // collect page data
            for (String lang : langs) {
                // "Don't publish empty pages." (hasContent>0) removed during SeiteSichtbar refactoring.
                copied = true;
                TocEntry p = createTocEntry(seite, lang);
                parent.get(lang).getSubpages().add(p);
                pages.put(lang, p);

                // copy .html files
                File src = new File(seite.filenameHtml(lang));
                if (src.isFile()) {
                    String html = FileService.loadPlainTextFile(src);
                    html = ViewSeitePage.keywordsTransformer.transform(html, lang, branch);
                    FileService.savePlainTextFile(new File(targetFolder, lang + "/" + src.getName()), html);
                }
            }
            if (copied) {
                // copy images
                File src = new File(sourceImgFolder, seite.getId());
                if (src.isDirectory()) {
                    FileService.copyFiles(src, new File(targetImgFolder, seite.getId()));
                }
                
                new AttachmentsSO(seite).publish(new File(targetFolder, "attachments")); // copy attachments
    
                copyHtmlAndImg(seite.getSeiten(), pages, targetFolder, branch); // recursive
            }
        }
    }

    private TocEntry createTocEntry(SeiteSO seite, String lang) {
        TocEntry p = newTocEntry(); // needed fields: id,subpages,labels,title,helpKeys
        p.setId(seite.getId());
        p.setTitle(seite.getSeite().getTitle().getString(lang));
        p.getLabels().addAll(seite.getSeite().getTags());
        int levels = seite.getSeite().getTocHeadingsLevels();
        if (levels > 0) {
            p.getLabels().add("toc-h-" + levels);
        }
        levels = seite.getSeite().getTocSubpagesLevels();
        if (levels > 0) {
            p.getLabels().add("toc-s-" + levels);
        }
        p.getHelpKeys().addAll(seite.getSeite().getHelpKeys());
        if (seite.getSeite().getHkh() != null) {
            for (HelpKeysForHeading i : seite.getSeite().getHkh()) {
                String hk = i.getHelpKeys().stream().collect(Collectors.joining(","));
                String e = "$$$" + i.getLanguage() + ":" + i.getHeading() + "$$$" + hk;
                p.getHelpKeys().add(e);
            }
        }
        p.getLinks().addAll(seite.getSeite().getLinks());
        return p;
    }

    private TocEntry newTocEntry() {
        TocEntry ret = new TocEntry(); // AJ will hier Setter haben.
        ret.setHelpKeys(new ArrayList<>());
        ret.setLabels(new TreeSet<>());
        ret.setLinks(new ArrayList<>());
        ret.setSubpages(new ArrayList<>());
        return ret;
    }
}
