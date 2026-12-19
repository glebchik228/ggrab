package app.ggrab;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static app.ggrab.Media.Service.*;

final class SiteCatalog {
    record Site(String name, Media.Service service) {}
    private static final Map<String, Site> SITES = new LinkedHashMap<>();

    static {
        add(YANDEX, "Яндекс Музыка", "music.yandex.ru music.yandex.com music.yandex.kz music.yandex.by music.yandex.ua music.yandex.uz music.yandex.com.tr");
        add(MUSIC, "YouTube Music", "music.youtube.com");
        add(SOUNDCLOUD, "SoundCloud", "soundcloud.com snd.sc");
        add(SPOTIFY, "Spotify", "spotify.com spotify.link");
        add(YOUTUBE, "YouTube", "youtube.com youtu.be youtube-nocookie.com");
        add(PORNHUB, "Pornhub", "pornhub.com pornhub.org pornhub.net");
        addAll(AUDIO, """
                Bandcamp bandcamp.com
                Mixcloud mixcloud.com
                Audiomack audiomack.com
                Audius audius.co
                BandLab bandlab.com
                Jamendo jamendo.com
                HearThis hearthis.at
                Freesound freesound.org
                Vocaroo vocaroo.com voca.ro
                Soundgasm soundgasm.net
                Apple_Podcasts podcasts.apple.com
                iHeartRadio iheart.com
                TuneIn tunein.com
                Simplecast simplecast.com
                QQ_Music y.qq.com
                NetEase_Cloud_Music music.163.com
                Zing_MP3 zingmp3.vn
                """);
        addAll(VIDEO, """
                VK_Видео vkvideo.ru vk.com vk.ru
                VK_Play live.vkplay.ru live.vkvideo.ru vkplay.live
                RUTUBE rutube.ru
                Дзен dzen.ru
                Одноклассники ok.ru odnoklassniki.ru
                Telegram t.me telegram.me
                Смотрим smotrim.ru
                Яндекс_Диск disk.yandex.ru disk.yandex.com yadi.sk
                Coub coub.com
                Boosty boosty.to
                Mail.ru my.mail.ru
                TikTok tiktok.com
                Instagram instagram.com
                Facebook facebook.com fb.watch fb.com
                X/Twitter x.com twitter.com
                Reddit reddit.com redd.it
                Tumblr tumblr.com
                Bluesky bsky.app
                Snapchat snapchat.com
                Likee likee.video
                Pinterest pinterest.com pin.it
                Twitch twitch.tv
                Kick kick.com
                Vimeo vimeo.com
                Dailymotion dailymotion.com dai.ly
                Bilibili bilibili.com bilibili.tv b23.tv
                Douyin douyin.com
                Weibo weibo.com weibo.cn
                Niconico nicovideo.jp nico.ms
                Naver tv.naver.com
                Rumble rumble.com
                Odysee odysee.com lbry.tv
                BitChute bitchute.com
                Streamable streamable.com
                Loom loom.com
                Wistia wistia.com wistia.net
                TED ted.com
                Internet_Archive archive.org
                Google_Drive drive.google.com
                Dropbox dropbox.com
                Patreon patreon.com
                Newgrounds newgrounds.com
                9GAG 9gag.com
                IMDb imdb.com
                BBC bbc.com bbc.co.uk
                CNN cnn.com
                ESPN espn.com
                Bloomberg bloomberg.com
                The_Guardian theguardian.com
                National_Geographic nationalgeographic.com
                Kickstarter kickstarter.com
                Udemy udemy.com
                XVideos xvideos.com
                XHamster xhamster.com
                XNXX xnxx.com
                RedTube redtube.com
                YouPorn youporn.com
                RedGIFs redgifs.com
                """);
        addAll(GALLERY, """
                DeviantArt deviantart.com
                ArtStation artstation.com
                Behance behance.net
                Pixiv pixiv.net
                Flickr flickr.com flic.kr
                Imgur imgur.com
                ImgBB imgbb.com ibb.co
                ImageBam imagebam.com
                Imgbox imgbox.com
                Unsplash unsplash.com
                Pexels pexels.com
                500px 500px.com
                VSCO vsco.co
                SmugMug smugmug.com
                Wallhaven wallhaven.cc
                WallpaperCave wallpapercave.com
                Wikimedia_Commons commons.wikimedia.org
                WikiArt wikiart.org
                Steam_Community steamcommunity.com
                SteamGridDB steamgriddb.com
                MangaDex mangadex.org
                Webtoons webtoons.com
                Tenor tenor.com
                Danbooru danbooru.donmai.us
                Zerochan zerochan.net
                """);
    }

    private static void addAll(Media.Service service, String lines) {
        lines.lines().forEach(line -> {
            String[] pair = line.split(" ", 2);
            add(service, pair[0].replace('_', ' '), pair[1]);
        });
    }

    private static void add(Media.Service service, String name, String domains) {
        for (String domain : domains.split(" ")) SITES.put(domain, new Site(name, service));
    }

    static Site lookup(String host) {
        for (String key = host; key.contains("."); key = key.substring(key.indexOf('.') + 1)) {
            var site = SITES.get(key);
            if (site != null) return site;
        }
        return new Site(OTHER.label, OTHER);
    }

    static void print() {
        var sites = SITES.values().stream().distinct().toList();
        System.out.println("Распознаваемые сервисы (" + sites.size() + ")");
        var groups = sites.stream().collect(Collectors.groupingBy(s -> switch (s.service()) {
            case AUDIO, SPOTIFY, MUSIC, SOUNDCLOUD, YANDEX -> "Музыка и подкасты";
            case GALLERY -> "Изображения и галереи";
            default -> "Видео и социальные сети";
        }, LinkedHashMap::new, Collectors.mapping(Site::name, Collectors.joining(", "))));
        groups.forEach((group, names) -> System.out.println("\n" + group + "\n" + names));
        System.out.println("\nОстальные ссылки обрабатывает yt-dlp. Для фотогалерей можно указать --gallery.");
    }
}
