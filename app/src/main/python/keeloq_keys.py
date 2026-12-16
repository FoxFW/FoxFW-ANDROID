# KeeLoq manufacturer keystore for on-phone forge/crack.
#
# The key list is stored OBFUSCATED (SHA-256 keystream XOR + base64), decoded at import, so the
# plaintext manufacturer keys are not sitting in the public source tree. This is obfuscation, not
# security: the seed below lives in this file on purpose, so the project still compiles and runs
# unchanged with no extra steps. Regenerate with scratchpad/gen_keys.py from the clean keystore.
import base64, hashlib

_SEED = b"FoxFW-keeloq-keystore-obfuscation-v1"

_ENC = (
    "dNqB+Ix5Deg9JBAino5+S21N6j05xmoKFVZ/jxdjZvrwPWTwTlu5Ni2a5myvwOiUpNqrCJljvCBrDz0TiUNVxrxOFk59v2XYjC2U"
    "mXzS9N/fiwBtFapv8ltBboEKS/CQcbYquDAALnlKOSOWoQcQMSCyALhuHBRHcKhd2ptV2vN6VMutukTM5dHtSgD5EuBI5NllYvp9"
    "RYtP70Drv/KoS+HkimpP0wJU4WOdCgBbTS28P7O5epAKTPnHF3eEboHZ66UjLOLr3O3GCvrG7eh+enxKmMg4V9lpNXIChR5k/vYP"
    "7SSkdv4XBkvhEekkqSy6uB4LI4q4Jl/5G2SaFwaQ0b+qyayp2YIKjp4Q04NdrovDucYBx3OiSBuHaqbuuRYkWLfWSK9+eHX8obeq"
    "nIS0jDmb4RsusqfsVfSVwxn24q2cRNFFo4xyJ5neKLuTqf9LbC6R1RBifqv1apXjvIuSVdasUeccqP2/jfsJ1m/t4SPCp037xznT"
    "uBdR+xwE7JEmQ2xaFx6B73LMPrgI9jO9XfgORCj8oYw56B+yiv1KyR23cfUFkkkCJO3g1HYPSpzRiuqaEEWOMxUQY5ZRpG4ZZlgn"
    "Fo72cLsgSaA8mQF2E2J/4P3kwoeqcUVaPA/t72CKHtoi7SKK32L+3kUbdxM0+GW7zHLKks9Fr8TrRo+oDnIwKAZ48nG2oV/3lyN3"
    "RtgfmH5hmTftPvbmR5pUjmIvt2hrQ5deCaXUco+A85jHcMQsdYDfMjMyv4qgkbinDUf2wduda4eh+bnsM8yXNupAW8DWVQqngmkw"
    "Gggwwn5vLD5WoybiZueiAJ+23hZ2LZHhJrtDA5qAwCKq10rncsYjFeEGGe0/Zrqa2tN6Yz2jJ5uXySXCsRP+2fQkg7NKo3PhsRFi"
    "Dq81BsZwWC3Xu5xERFSIb4ruONZ2reuloXwJAg2uOC1lLHnxq8yz3fqvtGMBa3/iqz0L89c031rcECY/k6TOFUIsS4EBo+RL5XDU"
    "2ZK6yfUrn+Y8mvp9tiSmhJV9Z6PJtYkDI2gQ0n1y1theInVOdSG5bHeBIPanVCuBx7rM5bVcOFzKlVnhADb6HXmph5HjexHm4Two"
    "1GcoW1qp92OmU4PRYmstGKEL5hQ1r4XHWlvXDflI1qUp89JFG2Gg1xLu3A7V6BKlDJwDGHarB6eTdV/aKnaWGWdbCvUVquGaPuhf"
    "dtgUIXfRPVgspya+E6/J7rEELrc8sv6Pf2J6KfPg+jtXudAg8LOx/Aknqae8esH4kxy52sXwr5gCyWXxION7FbPjKjKWqlok+f7E"
    "2OQqyONOAJ8ivtThDZUAxAWEZFFOBmis7Np3rHrVINK3/u0JcyG5LLt6JPEGBUBBJhWMWr0etibuCsXpLWwU9Cvfv2GSWSILjg1u"
    "c9CMpq6y8YMKwja3Eh304Vmy3DHIUBk6rylJeT51qhlcBj4sRSmID85a8iThpuuA5lvXRg21aO/onBgYfvvW0fmODIWE4FuiU5lq"
    "gVA1am8XwccBkUvTW8RE7gPtVJZ5Ua+/hvL7GKMQ9ItQEARBRtk55OyBPL1w+rTK/1vtv/oBTQrMFCpLSVn6YoFuGFbGp7PhfKPb"
    "/8FYME4fONp93ebutI8IDFvIqDcGXJhKN8WciUIK7zxRIJMV4+zVjoiuy32Fm9lJM53TzhRj7O/gu6xSUtlzXfaee8SKWohcVa/a"
    "lKt3tyEFtfT77Co3GimhzyhoyKYQgpnpC3Cj+DjZ0P2XQOZfIq2mtTsWA3xoz/GBMCzuCDZGWT+XAY/GGGVNlN3nWUlC3mngK6ga"
    "bgsFYxr1UdAoNh1uc9/kYMxRMCnlBjisc8fEMvu1er71+UieYdr5WwbdVHw26NbEsD1S9LQUeDQ/MmItHT2xCG+u9JoTL1zoWFZs"
    "ns7CkoEW8g9htWoNiP6ZO4OTPeoe7bXM8xpgtjsnw0CDxpljGoVjh+OppWVt4ZMB7W+XUm2B68uTkMgrWinpiJYQApGI8qLyga7G"
    "YO8TgHh/Ko83Kypb6Zg5jeI/BowiQhrLKxPrqwu9nviWPd/asHUAbO9CYEQKXU6A8Oe8SLrq7F3AdcuWyw8FX2QblNL4zZS1+bLI"
    "RP90lI+Xfp3qgs5nMWOYDNhaxVsGSVKP2bZjPACRJpGuWyQBlXmlZknpmryP33ctladI1sF1+N8Wbh3T+cxmRJv0/TGmCjhkIxIm"
    "6DfIU6jDf4HIijFuzS/jsyNqiqmogSxaes8hRJnja5kpdBGIX+vBuMMkDEDYxlss7EVHhZQjjD414CLFKdVOrUUEZX+Ef1XYWnHV"
    "gyFRBX1RE4tN1eMyK0lNuVU8aYT9kDEkWof9+DwbIPdlAtWxy6+ZUu57OMvoQlU6WEA8I2nVifPAQLXtL4r6iNr34faKHkddqUXf"
    "XCiDUQb9AjRfLxquvoz0zk0EnN8Tizx1vXM6n+FJ75YxvO7v/WF4tJMbRz5Ero4M5UUUeRxfMRnqWYZ6OpZy9hKIdWC0M+Qm8jzY"
    "nJhCVLtciQXqYUTyV2h6YZqU+e2RbTPNhsXqt6nUKMGRMdO448sb/1iQuRkue9E5cv3QukF3ouA9ppwANtgbQbPLx6DKTUV4rGId"
    "T5Z2eIJgscVWHoGL8GPpQgvWbkh1Te3NWhT4D3hdAWC6o65X7CZrHL99zatX5uejoCYklSAM7OQp6bWz+r6GydxT+J4U84LfH7JC"
    "JbCylUwUDFykwioslsIuLyGEfVLhtHJpWnfB5fAQZ5V7M7GdQbQGt15pD6sTWpVT1fnKWpHEEOSnqcCKGlzi3hSJov4fhPxsSM+I"
    "zS5UitHJs/L/fUtGSDvD8hwvkTws9YEpI86c3dYhexoboWoDjZ7ga3vhrG5qZLr62V/otvVbDVuiH67kBFCk/0zksx9RD41b6ZRk"
    "gkY/W1295e+02WJsVdciKrQcwUjrbWBhbI3MwuxaHIH+SFkyJGSvS8wpVvOTsH4az93S4XNynp5na+NNVMrx8pNqTFLqhMlRv2Nv"
    "NdkKCeOJYlebm9fIOlMoRFHqEopVxTVSVSZvCDnqP7GQFnoyQGCIl4qMbP/kmn5Pny2S8G2fAbp5T9VUS07XG9ShTC/D9m7Dt/38"
    "iVyl0AeKVsCHCFl1ytudunKF5PeXdZMpfGW+Fm8uA8zdQy+D4X7ojoSNQQ/ul+eTuvwEJiaJL0B9N6GaAY1MV5SmS95PNY3Z7Q9n"
    "cGPoRyrUL4sAQA8Zo5vv0lds6Oo92XgXVohKrmMUgt8MHfvbKZIRbnWTg87UkxwotnX+ugszJ5dEJ6BEHVXYIk5JIimxTh3r2oJ1"
    "oiPONDP7FA1Knv+Axg8PbuVt0ktKWLCoUvWoEutX9HHc76S2QWP+uD7+pMRiZyQRuBapIzEvTjrMxILkxkxKHOyx606nDrHj/1Ck"
    "4g7ewq901i1Y5oVlkmhQT6HDM9RiE4zTqRCRrGZng9Wrm7XhJr0gbcfqv0CfrD7ZlQkyixGKlScLFFJV6RSFSwt/ueMrjOdkZrMB"
    "GWBYbtFWT6fQvL6ay9QrQ37zim8/LAjDHbSQkBCq/WJ/FArPhuCm24zNBo9hpvSq8wpPE+bE/QNmrEC7Aakha4qIx4FLVSEVZU1w"
    "rzE7pqCltTvRSY5M1DJ8LULMA4j5/N2waPH4KW+51C1WVl3MuaOQbvs60TofPARjhWE9M9ciDqdvltWRSsd4bjSgwDhxx8LyK3w2"
    "uEJcxKgvEJfiwcgomwaCwmbaZo7CTg7kXi5GclalGcuAdpfCWs0Qe3NZFWz/ieydMLHY+OXrZhQY87br8FaLDzk+Gh690VCZmBxL"
    "7SUA1LurdgtA9zGwVo2L2NfUhOrIhoYg/Kd0ZaozcBoZRD6Xjjprc83P13w/zUwH2TInby2XOxZzqypO/rAJwTQ3i8pZ2R6lf4kC"
    "E3BFZfWmSYdERZU3oARTpGXFsrenQqUUUFDiWzz5k5WgRyXMqZVcZBy5wUW/upogaMfwfH3jI1535QcLsX1iuwsv2n8ifUFueS00"
    "cCjXy6h1zvIOaQORp9a/kuL235hPKxAolKyV1ob4VeW4/830InhAMLzyTcgekhSexbMlTN3CDIPQeYOKdPlK5uLRgxTiFBfUsrnW"
    "xse5olXqdvY+FDZFbPAEOiQi32FII2mK0Y7HUt3j3S4udkcASuATgWmQPcBtMcSbnzqNA3bixhr4aBiAYwD1EHup5SrzFpjBNEN6"
    "IxkzVm8K9v++TX4mntMfMdyg2u0KXqxOVj0urNFHQb2fZWNpOmcr6Ij6z+bmaMwfWGQp299G94YILXD23cRYxRWDF5ZP38eVe2uN"
    "3kSP89eUkG9UD7mk376jEU9eYRBeN8oH3WqKVBgIDiMLx6bAJeTnUYGYwOornsr5+4VOk2fQRFpGu64fdnkYRlrwe2zHVB3Ie9zx"
    "hTPwkqf2tZi4gK79uU5LTKShXBoJNSdGinkLEzCu8hSbgsVvhFnA73mWL67fTwWo+H2ERA6pCa7gO1DPJTrklsqwcwK4gnDr1pGd"
    "k55XpsBedgxRa6r+Jhv9RytwzZyQeqqRf/AzU1hbjd6F+5zpQynIZTLmDuft0xyD5fA/E6s//BZynY+FDc9sluY6grzKPdVnJofl"
    "6xWjiCj6K+2nUyCkxFm8dVYNgJDWYlPVCxGI9N9K60eVj5WKEm/9ybEjN9JjKCNx/9e2Q+QEU1/d4YkCI3Re7t25pDmTh02M2Ovh"
    "kr6gZVMASTn1hERkUtFHfD3FUiQiuf4gpzetRFlkcco+xLjJhZW2/MCiLBAKccTi7D+x0TV6YaGJBtwFXEC6M54ELFndKHRROpX7"
    "SYEAQ4HkwOAN5RqpETRb3GhBjQZRA+sLDUJKdBhks95uU9X+yJlsqGsJkTBymArcs+O6FN1SI9k19hiuL9yOGeE8HLeMyKxG+qmO"
    "Ogb1Y2WwBu+9WnFqKX/T5OY/RXtpeosVSpKqtqprmVa2fxAjaIVtXb0aI+/fMGRElUyhflh/kaVbkwzfcQ8M6Qq23JVWIO7zQwq+"
    "q70tMNH9Orx0theeEmG3jNvdQBcDCa2xlzqptgsP03PXRBlH7QbOSZO7Pw63dDJMGDsRCIEaSfmXfzXl7SJzZyQjciaXU8Rotdy1"
    "/DbMeXhiLlTC/IOemO67SDo6qvL2CjkC8WyOrJv44TrVhKAZZLpv/8VC4emRuB1KRlJFmlQb2IiJ5aRyiDYmQTFNPiuvbMkuTFq7"
    "LpIQ1EYtMirsxdHB8HDHZM6+ilils4+Vm2U53JAvMeg09KFBCi/epqg93Q5pQoNO5S5kaDFe56XM5GzTQzxCnzftP9C+PCD24gEg"
    "HIZBmV+/eTzsVT+rh25rNBsRKmDqskWiRTSO3K+v49eg3qwgkjN5OqMpYPqjV7HI92BipwbOzaUJ59i6/IigVOshNXwSBMM92IFZ"
    "wHPwn3ts0s4QROM/gfY5dRQoU1cg7OrbrjKiu0addpmaGPBuHRGcs0UMxQKQkdHK+kJQxDipidXB0pHkaqIiAvuSDNCKVuv1mtLk"
    "oKrY9MqTDPbMAHwwgQZVlR3d6cZLKvRjF69OzWes1upp+1l2MymIKbuwEKPBWU3XOQ0UCuJjggu2di3cIt8TmbPQRn8vbzx+YRiv"
    "DsF61ISTfG9ZjP8//hFDC8jIjm/ilvApTXRy8qW9LAVO5BBJFLc5P9uvNSy/4Kftme0E7Hf3K5ujdEBQMLIYx0aLrBqD8YNa+aAX"
    "mjsi7UmEeH0qHs9bc8pTmwZfp1M14lIZBC11fTT6qvSD4ReeaiGXVsjkprLk9mO2lY5HZfHcKGZue0vmImm0OrG/4K+doUHRFhmQ"
    "IszderPrYf7yRfyOOaPgtYbu3yCZDHt4bDDiI3098F+cdZEKmBxKUwySfG5LALW6H4a0rOgBZdd0bFp5KhEGgH/yHkef2ILWP5C0"
    "TF6rWajBDJoPpIafTsexF63c5Cw6ZPbjAtobz8t18hzrisNP0F4TJuBTpQS5Qu0kBKxsIV6uqb61XFoGmxDbWAVp/ccgXEywXt05"
    "k9nVCbtGyiUgFCxJvkjWnSuzIi6x60GTeyFtL60vBKIzRna3UFAYBToa3tbKbTVPZaDrSIY+Cx1J2m48SmKIb0nUPnm3zEQnIWN4"
    "cMy9GHOdHS+u0N3rcENjTnFoPb3td5A5o8Ifq3Xd4CCHmUAWa+mJhTxkPdnaCTv062xWs5lM3n16hJaXo5vq3exsjtC0HF1z/iLV"
    "Sba0HVUZ6oLaDI1jeIiUDvQgQRFee5kgf3jUcZeAd2pD3x29GioCrCI1oihuF/ewb0MFBSM1BDpOCCuPNj/PDlxIwhv/EG7jf9LD"
    "qU8k2tbxoBCJCiBUCvdM0X2yxEZY1O8EgTpu1NDbD7Wuy4FJgFCIWjO+h2Xb/ttnEzXh97JixfPXITypdx3rM+psis3bao73fT77"
    "ubCeJSYoTDgcSw8EZLkeYeEDuIGvBgpYmRvGQiMu/ua03U4zNiOsvM5iA/SjrN3wsxwZ+2RwHYFIGJi0RawFBvZgEA107JKOh5dZ"
    "vOqw0QdSTwJagwZe5H/aEFrVFbYL1u2VPnCQ0ockt1JAzibdACYMBDLA6HEb34JYzCf+cZjYF341fcRzgyHSXciTU+6DKyMTFhOK"
    "k2secwWpydxab1fJxSCYjzfkg7xYLT2yfZQb9LUhHmxDvze56dlECNMiYBC9XV+YkiUpsAcuVL3OQ0XRvhNUtsOa3f87p0r8YNI9"
    "6sXObbF8/uuUvyGE/Ll4NY+ysso5uf40xDwqy0mhR869AT8tFDj53buGmKopCNc1VebSGrcDS2t7HjnO83gR9QJuChZratc3kHNY"
    "HRUD+J1huN4O13wODtiqes1FqBx6Saelvg63ph3csiZCqYPnk2SIQXkEexj4Fx+sQoQz7Q5iC0X0TZCH4JurXJH52K21dnWIhg0u"
    "Crky5DxeWflZ9PlvRmEuH1O5N4yrMB9foPnRPr50expGqbh/LqZQnRMruQwLtoOd4qZPeBZgwZvY9omHNcnfudmXTqstCYj7RBL4"
    "vuHRShg70ZG0kN5AvuCK0kwLdWkztUm8sUeG3LXkvsOXVazcNGAilRGQqPw0GkJmFC7YcYTsKeUdEOrAail69P3f4fcoRLIRPWPV"
    "NEz88tofJWuU9J2gZM6yltj3p+5ZPUQBYfkpW7zdmXJ9qZ9LjkYGEWM/sRrLFnPjGdqLiw6d7mDduAIeVsAZ6N+grCs4EbtJrVE1"
    "GZ7Lo2CN1gen5HipX3QeDdFqWOWIAIZ51BldHiC92TdJXbdRjRQ47rUGkUWQkFPBfrBUmelZU5qVopelL7bNSjGrZubtNv+6tHTN"
    "aWycerXDvGKXYjO/Ih788EVLogDPddLMkmN9qJFS+HZ0FCfbQRmZkaZcJFa+/9crK9/WJRJy2Yz9csCLCwGiaNHktxgrp8CnaIWS"
    "7MWa2WEYZvwx20Ee42NkPh8aUOOHlp3MC6pcuV/TnS4bwsK6PBslFM8czT34gcdd5bYOUKYuVMjfPtM+Q/liNnjgm9+GaOZq7wyU"
    "2Osij/jIrSzGfS98FaXxJvqO/Gv27Nb+E96uo1Qh0GYYu4BRy5EaJjb3NflPTg5jglqTZkILNGKvgwAbU+b7Q26iw65QEi/+nZJA"
    "ZCRONjFfnJqhsUIekcXXd48uexOWtGjrvXUZltY8Ixx3Bf5G7i3OOm1BGinxbrVJqau/LOn0V9GNTZY4Go6TmjCV7Y5tJsTIBIuq"
    "Xu6TWKbYnUWurOISOSTRxg1dMsweVIyQuGxCRFm/+iPrkLWaG4/tbNJNwNZ3oIAmXla+Sechi71LWEQWLOVswgu7t68TYu0Qhp0V"
    "AyQXfVGJZam2c8A09IXWa1OhcZDmyIa5adlJ1RVsobIVDEdxByOFlmhs5RipDJ9mII+Io4t/9MmpqivAfZFryGq5MjIX+5oQiRak"
    "5Lv0N4oawkUBQq+y7CnVfXhsnwoPbocxe6hne37zWQtIeCCYo7qr2ItQVUIZEOpxI7wrVdZ++ObpCWN5oTbiUdKjn/s97z03ewIz"
    "Nrwdh2E0olXnrtBfP+N7h7rFPF+DyvaTSU+IUUxmcrTzUg1ezQYWDWV3DgT9B2RUVLXJ74leOJrxfMnXBXLEyTPY5krkaa4gwox3"
    "l87B949CYBo32Eo6SnJ/Qd+BxNWTRvM1fipA/WPHE7AK7GFYPVPqYfkWoIj/UZvxNnW8/zJZtem/EtOEDD33z7O3nLRLh2XuOVLY"
    "nZpuvWbys9NVUHmS/oY51MMsJXWZJlUO+S6qVYELULmV0D7vbX96cMUg/foi/IFFWUEXFkoTU88/vikmZTzi1a8FWPbtqIdyRDdd"
    "Hoaab5pVQYkQSE0bHM5VXq5t8WfEy7V9emTYEvCCSIMS99RyqtWW5dP+pEgg0aEtrDMSQnS+UfpQPqCR/a26GytOhAET41tQxBDg"
    "crTFy/VddwtnaoBHekAUdhe3S7dME67ExrP8EOQaIryyvfuYjB1jTCuxPeVC8ufC2wzG0uPQN+TJ4VaIu1XzXk+Ltf++7oJEcXtd"
    "76opgSR5snmC6FhIo0yFRRfr6HqZVxbJic9gchvdzqnbw+YI8uHrjz9sfc6cFDzCFKMUE4FH+jJKd/52FOp9ulsb2dUrWca7jK+t"
    "YpvZJB+HLR5foL9Cq/i1coveMXxyFT8B5DGLhwqeHbdalttLDcSGt6Uw9CcLhzj4vHkTcaONgbUndj9AjmgFlvEcmnzgII4q3Vd7"
    "2pOVFaNcyZeL5XSOBWxK7KtAB64vwdnAWU0fttsuC5NBol1F8WwC20lQwBlz31XTbQrAnpmiBL3CduQKmYw9xmp/dLEknpcPCyVE"
    "IXf+kH6pro9jaA/ocGBFOiuAVLEAl0ZxI/+17k/aRgR8PfCWxAHD9SBJPKqQTlJFNvWv3DgR6uo/DeBcce5Bo0jYdCfWcge8OcZb"
    "GdDRJi3s3chFuBvDSZGGj3xpXzjrhUblRh19k+GNcCl52a19w+94pK7zeDnV7sjY+l4IlF5HgJ+wfBkLDYrfeCKyL1tu6C5R2Al0"
    "bGQ0tXRov8gUIK6Gy7+N5IbOahXdLkzP0j2S88XHk5obUd6IyYbV1n+ZUl5gSbMi3I7+pT1TEXYvYmn2t/4wDFPjINDvbizZ5pay"
    "uC6H/uE4wH0o0hlUgf4ZNWpD0q2MIDwKkRBobbqlOpqhK2nNyuWbaMQtUtCgSebehVbsOafIqDgyEwkA2+ECNJDIzoo7Z2jQwCW7"
    "4cDUOYMetNLG6TdX84oD84y1vEzHBZAadsuDINzKLrvJFbMWd/1dsGj0mSUzHhqlIl+PR8G55e1mcehCA45KsnRttVyxJ5bu6Dc/"
    "IvSvw5b2MYgIPfNWTmbDSEQlCgDQf6YlhhxsbLDuwCerqcS0IglHrqGa2Ef+PYX0UWYS+7dbOJf43WRSLoCTGD26ONuL9dcqC/sA"
    "D2lurKlNZzVkDnynWJRQ41/I427GquFVMJVsOMrOcbBXy7QoCOvE1tBmNIyUhs1xLNkEgKSlWAQLYxzRLDM9u2eRaLezfBKfclC3"
    "wbMTPCItTOmJ+VYISZBSICcT1GV9Dt4y6kwcavWdMeAv6D3E0akNeJ590iMjbJJRRNkvALn519ktAyBvNIk36b/1f1tM8z+kLMxG"
    "odymhuvU6LfWt2sMdrceyHaIy43AZfDwyKQ/E33kddE1HCs205M4GCtsqASMuHkqsxk7PSj9N5Ko5hvpxlUGIvr3+o5p95E08/em"
    "VE2TwZX3qdoZnBzWjSx8Mq2XbX/xw/F5jFghJt3edUxRjSoQ/iHILhA72rJ4o+m4GYiXZ2XUNooWBQ4L9Z2+9GeShKlO83WfNkfg"
    "jv+W0Uq9nm91tVPhg9eaRMhPhyxPnxaYC/CvtLQE0L9VyFmLFTCKZ7Up3wMYM7ghluz39UD1FZ2DH87p4bWehPWcXSvA4VBUuF4z"
    "Id+LO6KppHj4MVJfyUBCZZL8ug0Us6NE7SLMGTNQRChf/MimMMVPUlxXxIBNKVrb18yL8PH7pptvs6hU99YfCl/QKJbO/IR1aBRR"
    "g79RCYy5tQO6ctpRrbEJLcXsW6iUo85p13ISLvSaFFjCbh5z/KrVYrRWlHk7NmfHOTANHVf0BE3EexvO4xFhRb2DnZFP+bVDH7F6"
    "F02kvmkS2aE1eWNDqRKP48FhDgWRQyLso5uEtzcok7jySapTwKnzjBj98oradzsLF+c+mDvEYF3pM2cKQGUMcWXP4XuDVGVJVUAB"
    "pTgLGgmSXvHTwGG38oR+Kk/524K4yP5u6CRfEa4Turtf3b4HNOXzCoN66UEMVrw4RR5IwyxSt3D3m/+o5VXcm8k9NTkxxMOBLBoE"
    "NlpqI84ucSxNyVvHVzxEcjgMBmViZtUPRFY1nA7DSRyDZV5C7IB5uA5UHI3S1QP9JDTmeVSrXMrlhl/4guvrlq7n8vNhLpOv15pL"
    "336aT0+MhulQfBtpOgJl3bftquWlWdoUWNfZzwSY8jaA4Pgra++WkEAs4evzLVG9trMRGRikVFnaWfDst9fZtaX9gt9V8oKkQPSG"
    "2Xxa9DZvK+V8pObla3NWcL6wdWTA9Hmis2z48poJWQP3oSNJFEIT9xR/if5dTHpd62JZiaF9J6tkWkLe96ZgUNrNlvAJpXBlvVBW"
    "es3RDTqCpmc8LhROYAERKe6T1zkLLuuVayhP83mgEMQL8NvPSEtx4V9ENg7CBixNCc+p+OjYUrRSGfnwKUCbYKdJjKW2LUf1gJjQ"
    "Q2taYE9vzuUnUhETogWXP2s6uTfneKm9nMSYnI/X3hXpy1Tl5p93Nf9oVeRK4ZpMjE8eqAhgw8oD3wldYb0P2j1prlnHhEuxe6Nx"
    "A3MH1onqjrtX/EszAXhGWu4psaUVAM4LBL3owKPi2cAwA15Q3mBn5kp8yARaCSezYIeO3wtj8GNE0mPcl5OEnT89IXWf0DO6B1q1"
    "6fcVnStA2BQSQNf+iU2F6RagG44GWWPclKykpMdbX0dW0yMeY/O/PzCSjnQQEFA9aMxhCqOuRpgD5f/GBSmIztcZcxMrZqr7rgiP"
    "FhcnK0ubiDZleRzST1hpbh1/6MiRT9vF378qXaLGgIWgLAp7zGumOP3TwCRfgsrXv0tcvfooXSnoUdZeqjIj5P9G/Cq2E4pkQug2"
    "T8Mxharp21bWtwTsIKzPtaqPQbEi3gECza79kJyCmjGl+Ysn2a32CobNKjv7EEL9ptGNHRfuDcOiWiOpUg9AU4ukQZEFLhSgJ6VT"
    "FiaOfj7H0xgzzIdrx4SvC5HRtYtzmgsL7K0CJXXJombVlxjk4tpn0rWuH/VOEwERxyHIRQ4kptG4DyFBAtctff7khh5Iw6NWSWtj"
    "uu/yad5XGAs3lI9FngYd3tDBdpDVRyjb4H1EutIbE8C7/8O/ga0gqT7W4Dyvnpq1HmSDdcuBEC86ywIECqrZejMBg1hoIX7P9Nbb"
    "3vGu+FNnyxAm5xvhoR87FXwrI3Fpuw16v+Pots3/htVnmf08Hug8R6clpKYrliVHD3AEOlkVGPYC5y5SlmtMb6fAoWeR8lnAX/pa"
    "K7P+TU3nqOA6W2RmjuvLPYpTLFvcPExJjMIrU2nQhQ9CKW2kpLJerMcMQJsiQLbUMlcmS/rflPfOQnNS249EdjcMuWUkqME92gL5"
    "297BgC1bD6LkTWpCZQTp4h5aELHzGB27FDyWD558zAuMpkg7uc/ono9QpiFQNWmoYFPaUKfJR8JFbCFJB2zvSraOKOvueC2lHXhN"
    "EW9r5lxTVDjN5Zn+kAfGpaAh5gdeNz0E4EGkuZhGpZOYVWoxG2yWrZMdDdU+yBgevO0MMLS24zCvv4qJFQ/Pw+t5vtVX9BrmNQE4"
    "+wplIlpZjTZDHY6ox+C0VWF64O95ddeUWDap7N1Vap6ecNIo15eJHl1fo4SDej32yM1WW5ZBP5oSQg6kQ/tZWA3iyudz9IuD2x/O"
    "TD5HxgKR8SpfDsTL8mW/ZKh4fpH2T4nQiZKKC6rFaayeLA+XuiLi5H1g2d4+ls5EbDFG2jCZdoTLddOp7PgPV4QxpYTucMX+omaF"
    "GnzVieBxDv6Gp5Wua1iMlg9wtVkJn+1WvtU9S70cS+zM8HbjZ/h6XAVw4ASCoOrbBW6fMpnnWdWH3WtIp0acWXo3xdWM7kl1ZGpy"
    "j+u6A9EjpHhOAXyWCQsf8ukVKOkpoeSw"
)

def _keystream(seed, n):
    out = bytearray(); ctr = 0
    while len(out) < n:
        out += hashlib.sha256(seed + ctr.to_bytes(4, "big")).digest(); ctr += 1
    return bytes(out[:n])

def _dexor(data, seed):
    ks = _keystream(seed, len(data))
    return bytes(a ^ b for a, b in zip(data, ks))

def _load():
    raw = _dexor(base64.b64decode(_ENC), _SEED).decode("utf-8")
    keys = []
    for line in raw.splitlines():
        if not line:
            continue
        hx, lt, name = line.split(":", 2)
        keys.append((int(hx, 16), int(lt), name))
    return keys

# (key_int, learning_type, name)
KEYS = _load()
