package downloader;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public class Main {

    private static final int NUM_THREADS = 4;

    public static void main(String[] args) throws Exception {
    	// Disable SSL verification for testing (not recommended for production)
        disableSslVerification();
    	
        String fileURL = "http://localhost:8000/largefile.zip";
        String outputFile = "downloaded_file.zip";

        // Step 1: Get the file size properly
        int fileSize = getFileSize(fileURL);
        if (fileSize < 0) {
            System.out.println("Could not determine file size. Exiting.");
            return;
        }
        System.out.println("File size: " + fileSize + " bytes");

        // Step 2: Calculate ranges for each thread
        int partSize = fileSize / NUM_THREADS;
        List<Future<byte[]>> futures = new ArrayList<>();

        ExecutorService executor = Executors.newFixedThreadPool(NUM_THREADS);

        for (int i = 0; i < NUM_THREADS; i++) {
            int start = i * partSize;
            int end = (i == NUM_THREADS - 1) ? fileSize - 1 : (start + partSize - 1);

            // Submit download task for this byte range
            futures.add(executor.submit(new DownloadTask(fileURL, start, end, i)));
        }

        // Step 3: Combine parts after download
        try (RandomAccessFile output = new RandomAccessFile(outputFile, "rw")) {
            for (int i = 0; i < futures.size(); i++) {
                byte[] partData = futures.get(i).get();  // Waits for thread to complete
                output.seek(i * partSize);
                output.write(partData);
                System.out.println("Written part " + i);
            }
        }

        executor.shutdown();
        System.out.println("Download complete!");
    }

    // Method to get the file size with HEAD request
    private static int getFileSize(String fileURL) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(fileURL).openConnection();
        conn.setRequestMethod("HEAD");
        conn.connect();

        int length = conn.getContentLength();
        conn.disconnect();

        if (length > 0) {
            return length;
        }

        // If HEAD did not work, try GET with Range header
        conn = (HttpURLConnection) new URL(fileURL).openConnection();
        conn.setRequestProperty("Range", "bytes=0-0");
        conn.connect();

        String contentRange = conn.getHeaderField("Content-Range");
        conn.disconnect();

        if (contentRange != null && contentRange.contains("/")) {
            return Integer.parseInt(contentRange.substring(contentRange.indexOf("/") + 1));
        }
        return -1;  // Could not determine size
    }
    
    // Method to disable SSL verification (for testing only)
    public static void disableSslVerification() throws Exception {
        TrustManager[] trustAllCerts = new TrustManager[] {
            new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return null; }
                public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                public void checkServerTrusted(X509Certificate[] certs, String authType) {}
            }
        };

        SSLContext sc = SSLContext.getInstance("SSL");
        sc.init(null, trustAllCerts, new SecureRandom());
        HttpsURLConnection.setDefaultSSLSocketFactory(sc.getSocketFactory());

        HostnameVerifier allHostsValid = (hostname, session) -> true;
        HttpsURLConnection.setDefaultHostnameVerifier(allHostsValid);
    }


    // Callable task that downloads a part of the file
    static class DownloadTask implements Callable<byte[]> {
        private final String url;
        private final int start;
        private final int end;
        private final int partNumber;

        DownloadTask(String url, int start, int end, int partNumber) {
            this.url = url;
            this.start = start;
            this.end = end;
            this.partNumber = partNumber;
        }

        @Override
        public byte[] call() throws Exception {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            String rangeHeader = "bytes=" + start + "-" + end;
            conn.setRequestProperty("Range", rangeHeader);
            conn.connect();

            int responseCode = conn.getResponseCode();
            if (responseCode != 206) {  // 206 = Partial Content expected
                throw new IOException("Server does not support partial content. Response code: " + responseCode);
            }

            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {

                byte[] data = new byte[4096];
                int bytesRead;
                while ((bytesRead = in.read(data)) != -1) {
                    buffer.write(data, 0, bytesRead);
                }
                System.out.println("Downloaded part " + partNumber + " (" + (end - start + 1) + " bytes)");
                return buffer.toByteArray();
            } finally {
                conn.disconnect();
            }
        }
    }
}
