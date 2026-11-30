package gitper.jenkins;

import org.apache.http.client.methods.HttpRequestBase;
import org.pmw.tinylog.Logger;

import com.google.gson.Gson;

import github.soltaufintel.amalia.rest.REST;

/**
 * Open connection to Jenkins server
 */
public class Jenkins {
    private final JenkinsConfig config;

    public Jenkins(JenkinsConfig config) {
        this.config = config;
    }

    public String post(String path) {
        try {
            String crumbJson = new REST(config.getUrl() + "/crumbIssuer/api/json")
                    .withBasicAuthorization(config.getUserLogin(), config.getAccessToken())
                    .get().response();
            String crumb = new Gson().fromJson(crumbJson, Crumb.class).getCrumb();
            
            if (!path.startsWith("http")) {
                path = config.getUrl() + path;
            }
            return new REST(path) {
                @Override
                protected void initRequest(HttpRequestBase request) {
                    super.initRequest(request);
                    request.setHeader("Jenkins-Crumb", crumb);
                }
            }
            .withBasicAuthorization(config.getUserLogin(), config.getAccessToken())
            .post("").response();
        } catch (Exception e) {
            Logger.error("Error accessing " + path);
            Logger.error(e);
            throw new RuntimeException("Error accessing Jenkins");
        }
    }
    
    public String getUrl() {
        return config.getUrl();
    }
    
    public static class Crumb {
        private String crumb;

        public String getCrumb() {
            return crumb;
        }

        public void setCrumb(String crumb) {
            this.crumb = crumb;
        }
    }
}
