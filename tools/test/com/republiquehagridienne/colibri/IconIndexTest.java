package com.republiquehagridienne.colibri;

import java.io.*;
import java.util.*;

public class IconIndexTest {
    public static void main(String[] a) throws Exception {
        String assets = a[0];
        IconIndex ix = new IconIndex();
        ix.loadAliases(new FileInputStream(assets + "/icon_index.txt"));
        ix.loadPackages(new FileInputStream(assets + "/package_map.txt"));
        ix.loadKeywords(new FileInputStream(assets + "/keyword_map.txt"));
        System.out.println("alias=" + ix.aliasCount() + " pkgRules=" + ix.packageRuleCount());
        BufferedReader r = new BufferedReader(new FileReader(a[1]));
        String line; int hit = 0, total = 0;
        while ((line = r.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            String[] p = line.split("\\|", 2);
            String res = ix.resolve(p[0], p[1]);
            total++; if (res != null) hit++;
            System.out.println((res == null ? "--  " : "ok  ") + String.format("%-48s %-26s -> %s", p[0], p[1], res));
        }
        System.out.println("couverture: " + hit + "/" + total);
    }
}
