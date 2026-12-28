package com.dcard.lite;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public class FeedDiagnosticTest {
    @Test public void httpErrorRetainsBodyWithoutCredentials() {
        FeedDiagnostic trace = new FeedDiagnostic("v2/posts/infinityIndex?forum=job");
        trace.response(403, "{\"message\":\"blocked\",\"access_token\":\"secret\"}");
        assertEquals("v2/posts/infinityIndex?forum=job → HTTP 403 {\"message\":\"blocked\",\"access_token\":\"***\"}",
                trace.result(new IOException("HTTP 403")));
    }

    @Test public void authorPreviewIsBoundedEvenOnParseError() {
        FeedDiagnostic trace = new FeedDiagnostic(null);
        String prefix = "x".repeat(4000);
        trace.response(200, prefix + "private");
        assertEquals("HTTP 200 " + prefix + "…", trace.result(new IllegalArgumentException()));
    }

    @Test public void networkErrorOmitsExceptionDetails() {
        FeedDiagnostic trace = new FeedDiagnostic("v2/forums/job/posts");
        trace.failure(new IOException("private"));
        assertEquals("v2/forums/job/posts → ERR IOException", trace.result(null));
    }
}
