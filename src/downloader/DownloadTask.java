package downloader;

import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Callable;

public class DownloadTask implements Callable<Void> {
    private String fileURL;
    private String outputFile;
    private long startByte;
    private long endByte;
    private int partNumber;

    public DownloadTask(String fileURL, String outputFile, long startByte, long endByte, int partNumber) {
        this.fileURL = fileURL;
        this.outputFile = outputFile;
        this.startByte = startByte;
        this.endByte = endByte;
        this.partNumber = partNumber;
    }

    @Override
    public Void call() throws Exception {
        System.out.println("Downloading part " + partNumber + " (" + startByte + " to " + endByte + ")");

        HttpURLConnection connection = null;

        try {
            URL url = new URL(fileURL);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestProperty("Range", "bytes=" + startByte + "-" + endByte);
            connection.connect();

            int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_PARTIAL) {
                throw new RuntimeException("Server does not support partial content. Response code: " + responseCode);
            }

            try (InputStream input = connection.getInputStream();
                 RandomAccessFile raf = new RandomAccessFile(outputFile, "rw")) {

                raf.seek(startByte); // move to correct position

                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = input.read(buffer)) != -1) {
                    raf.write(buffer, 0, bytesRead);
                }
            }

            System.out.println("Part " + partNumber + " completed.");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }

        return null;
    }
}
