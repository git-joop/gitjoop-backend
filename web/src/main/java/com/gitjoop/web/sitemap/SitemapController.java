package com.gitjoop.web.sitemap;

import com.gitjoop.core.archive.SitemapQuery;
import com.gitjoop.core.archive.SitemapUrl;
import com.gitjoop.core.view.SiteView;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@Profile("!local & !dev")
class SitemapController {

    static final String NAMESPACE = "http://www.sitemaps.org/schemas/sitemap/0.9";
    private static final MediaType XML = new MediaType(MediaType.APPLICATION_XML, StandardCharsets.UTF_8);
    private static final MediaType TEXT = new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);

    private final SitemapQuery sitemap;
    private final SiteView site;

    SitemapController(SitemapQuery sitemap, SiteView site) {
        this.sitemap = sitemap;
        this.site = site;
    }

    @GetMapping("/sitemap.xml")
    ResponseEntity<byte[]> sitemap() throws XMLStreamException {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                .contentType(XML)
                .body(xml(sitemap.urls()));
    }

    @GetMapping("/robots.txt")
    ResponseEntity<byte[]> robots() {
        String body = """
                User-agent: *
                Allow: /

                Sitemap: %s/sitemap.xml
                """.formatted(site.baseUrl());
        return ResponseEntity.ok().contentType(TEXT).body(body.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] xml(List<SitemapUrl> urls) throws XMLStreamException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        XMLStreamWriter writer =
                XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
        writer.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
        writer.writeStartElement("urlset");
        writer.writeDefaultNamespace(NAMESPACE);
        for (SitemapUrl url : urls) {
            writer.writeStartElement("url");
            writeText(writer, "loc", url.loc());
            if (url.lastmod() != null) {
                writeText(writer, "lastmod", url.lastmod().toString());
            }
            writer.writeEndElement();
        }
        writer.writeEndElement();
        writer.writeEndDocument();
        writer.close();
        return out.toByteArray();
    }

    private static void writeText(XMLStreamWriter writer, String name, String text) throws XMLStreamException {
        writer.writeStartElement(name);
        writer.writeCharacters(text);
        writer.writeEndElement();
    }
}
